package io.github.alexpitcher.colonycaretaker;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.IServerWorkOrder;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.items.IMinecoloniesFoodItem;
import com.minecolonies.api.research.IGlobalResearch;
import com.minecolonies.api.research.IGlobalResearchTree;
import com.minecolonies.api.research.ILocalResearch;
import com.minecolonies.api.research.ILocalResearchTree;
import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.minecolonies.core.colony.buildings.modules.BuildingExtensionsModule;
import com.minecolonies.core.colony.buildings.modules.RestaurantMenuModule;
import java.util.Optional;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * Colony operations shared by {@code /colonycaretaker} (operators, any colony) and {@code /caretaker}
 * (a player's own colony). Each returns the lines to send back. Everything goes through MineColonies'
 * own APIs and checks; nothing edits colony data directly.
 */
public final class ColonyOps {
    public static final String UNIVERSITY = "minecolonies:university";
    public static final String COOK = "minecolonies:cook";

    private ColonyOps() {
    }

    public static List<String> status(final IColony colony) {
        int sick = 0;
        int hungry = 0;
        int loaded = 0;
        for (final ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            sick += citizen.getCitizenDiseaseHandler().isSick() ? 1 : 0;
            hungry += citizen.getSaturation() < 10 ? 1 : 0;
            loaded += citizen.getEntity().isPresent() ? 1 : 0;
        }
        final int claimed = KeepAlive.claimedChunks(colony).size();
        return List.of(colony.getName() + " (colony " + colony.getID() + "): "
            + colony.getCitizenManager().getCitizens().size() + " citizens (" + loaded + " in world), " + sick
            + " sick, " + hungry + " hungry; " + colony.getWorkManager().getWorkOrders().size() + " work orders; "
            + colony.getResearchManager().getResearchTree().getResearchInProgress().size() + " research in progress; "
            + (KeepAlive.wanted(colony.getID()) ? "kept active" : "normal activity") + ", colony day " + colony.getDay()
            + (colony.getWorld() instanceof ServerLevel sl && KeepAlive.advancingDays(sl.getServer().overworld())
                && KeepAlive.wanted(colony.getID()) ? " (auto day every " + CaretakerConfig.ADVANCE_DAY_MINUTES.get() + " min)" : "")
            + ", "
            + KeepAlive.forcedCount(colony) + "/" + claimed + " claimed chunks force-loaded");
    }

    /** Raise every citizen below {@code below} saturation to {@code target}; never lowers anyone. */
    public static List<String> feed(final IColony colony, final double below, final double target) {
        final List<String> fed = new ArrayList<>();
        for (final ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            final double before = citizen.getSaturation();
            if (before < below && before < target) {
                citizen.setSaturation(target);
                citizen.markDirty(20);
                fed.add(citizen.getName() + " " + String.format("%.1f", before) + "->" + String.format("%.1f", target));
            }
        }
        return List.of(fed.isEmpty() ? "Nobody needed feeding." : "Fed " + fed.size() + ": " + String.join(", ", fed));
    }

    /** Cure sick citizens (what a successful golden-apple hand-feed does); optionally heal everyone in the world. */
    public static List<String> cure(final IColony colony, final boolean heal) {
        final List<String> cured = new ArrayList<>();
        int healed = 0;
        for (final ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            if (citizen.getCitizenDiseaseHandler().isSick()) {
                citizen.getCitizenDiseaseHandler().cure();
                citizen.markDirty(20);
                cured.add(citizen.getName());
            }
            if (heal && citizen.getEntity().isPresent()) {
                final var entity = citizen.getEntity().get();
                if (entity.getHealth() < entity.getMaxHealth()) {
                    entity.setHealth(entity.getMaxHealth());
                    healed++;
                }
            }
        }
        final String curedText = cured.isEmpty() ? "Nobody was sick" : "Cured " + String.join(", ", cured);
        return List.of(curedText + (heal ? "; healed " + healed + " to full health." : "."));
    }

    public static List<IServerWorkOrder> ordersAt(final IColony colony, final BlockPos pos) {
        final List<IServerWorkOrder> found = new ArrayList<>();
        for (final IServerWorkOrder order : colony.getWorkManager().getWorkOrders().values()) {
            if (pos.equals(order.getLocation())) {
                found.add(order);
            }
        }
        return found;
    }

    public static String describe(final IBuilding building) {
        return building.getBuildingType().getRegistryName() + " L" + building.getBuildingLevel() + "/"
            + building.getMaxBuildingLevel() + " at " + building.getPosition().toShortString();
    }

    public static List<String> buildings(final IColony colony) {
        final List<String> out = new ArrayList<>();
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
            final List<IServerWorkOrder> orders = ordersAt(colony, building.getPosition());
            out.add(describe(building) + (orders.isEmpty() ? "" : " | order " + orders.get(0).getWorkOrderType()
                + " -> L" + orders.get(0).getTargetLevel()));
        }
        return out;
    }

    /** What the hut window's Build/Upgrade button does, with all of MineColonies' own checks. */
    public static List<String> buildOrUpgrade(final IColony colony, final BlockPos pos) {
        final IBuilding building = colony.getServerBuildingManager().getBuilding(pos);
        if (building == null) {
            return List.of("No hut at " + pos.toShortString() + " in this colony.");
        }
        if (!ordersAt(colony, pos).isEmpty()) {
            return List.of(describe(building) + " already has a work order.");
        }
        building.requestUpgrade(FakePlayerFactory.getMinecraft((ServerLevel) colony.getWorld()), BlockPos.ZERO);
        final List<IServerWorkOrder> after = ordersAt(colony, pos);
        if (after.isEmpty()) {
            return List.of("MineColonies declined a work order for " + describe(building)
                + " (needs research, a higher parent/town hall or builder level, or it is at max level).");
        }
        final IServerWorkOrder order = after.get(0);
        return List.of("Work order " + order.getID() + ": " + order.getWorkOrderType() + " to level "
            + order.getTargetLevel() + " for " + describe(building) + ".");
    }

    private static IBuilding firstOfType(final IColony colony, final String type) {
        IBuilding best = null;
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
            if (type.equals(String.valueOf(building.getBuildingType().getRegistryName()))
                && (best == null || building.getBuildingLevel() > best.getBuildingLevel())) {
                best = building;
            }
        }
        return best;
    }

    /** Research the colony may start now (MineColonies' own canResearch), ordered by depth then id. */
    public static List<IGlobalResearch> availableResearch(final IColony colony) {
        final IBuilding university = firstOfType(colony, UNIVERSITY);
        final List<IGlobalResearch> out = new ArrayList<>();
        if (university == null) {
            return out;
        }
        final IGlobalResearchTree global = IGlobalResearchTree.getInstance();
        final ILocalResearchTree local = colony.getResearchManager().getResearchTree();
        for (final ResourceLocation branch : global.getBranches()) {
            final List<ResourceLocation> queue = new ArrayList<>(global.getPrimaryResearch(branch));
            while (!queue.isEmpty()) {
                final IGlobalResearch research = global.getResearch(branch, queue.remove(0));
                if (research == null) {
                    continue;
                }
                queue.addAll(research.getChildren());
                if (local.getResearch(branch, research.getId()) == null && !research.isHidden()
                    && research.canResearch(university, local)) {
                    out.add(research);
                }
            }
        }
        out.sort(Comparator.comparingInt(IGlobalResearch::getDepth).thenComparing(r -> r.getId().toString()));
        return out;
    }

    public static List<String> researchList(final IColony colony) {
        final List<String> out = new ArrayList<>();
        if (firstOfType(colony, UNIVERSITY) == null) {
            return List.of("This colony has no university.");
        }
        for (final ILocalResearch running : colony.getResearchManager().getResearchTree().getResearchInProgress()) {
            out.add("In progress: " + running.getId() + " " + running.getProgress() + "/"
                + IGlobalResearchTree.getInstance().getBranchData(running.getBranch()).getBaseTime(running.getDepth()));
        }
        for (final IGlobalResearch research : availableResearch(colony)) {
            out.add("Available: " + research.getId() + " (tier " + research.getDepth() + ")");
        }
        out.add("Completed: " + colony.getResearchManager().getResearchTree().getCompletedList().size());
        return out;
    }

    private static List<String> start(final IColony colony, final IGlobalResearch research) {
        research.startResearch(colony.getResearchManager().getResearchTree());
        colony.getResearchManager().markDirty();
        return List.of("Started research " + research.getId() + " (tier " + research.getDepth() + "); item cost skipped.");
    }

    public static List<String> researchStart(final IColony colony, final String id) {
        for (final IGlobalResearch research : availableResearch(colony)) {
            if (research.getId().toString().equals(id.trim())) {
                return start(colony, research);
            }
        }
        return List.of("Research " + id + " is not available now (already started or done, or university level,"
            + " parent research or building requirements are not met).");
    }

    public static List<String> researchNext(final IColony colony, final int max) {
        final int running = colony.getResearchManager().getResearchTree().getResearchInProgress().size();
        if (running >= max) {
            return List.of(running + " research in progress; not starting another (max " + max + ").");
        }
        final List<IGlobalResearch> candidates = availableResearch(colony);
        return candidates.isEmpty() ? List.of("No research available to start.") : start(colony, candidates.get(0));
    }

    public static List<String> newDay(final IColony colony) {
        final int before = colony.getDay();
        final int after = KeepAlive.newDay(colony);
        return List.of("Colony day " + before + " -> " + after + " (citizens woken as at sunrise).");
    }

    /**
     * Inspect or change a farm field (scarecrow): set its crop and/or assign it to a hut, as the scarecrow
     * and hut windows do. {@code seed} and {@code hutPos} may be null to leave them unchanged.
     */
    public static List<String> field(final IColony colony, final BlockPos pos, final ItemStack seed, final BlockPos hutPos,
                                     final boolean unassign) {
        final Optional<IBuildingExtension> found = colony.getServerBuildingManager()
            .getMatchingBuildingExtension(e -> e.getPosition().equals(pos));
        if (found.isEmpty() || !(found.get() instanceof FarmField field)) {
            return List.of("No farm field (scarecrow) at " + pos.toShortString() + " in this colony.");
        }
        final List<String> out = new ArrayList<>();
        if (seed != null) {
            if (seed.isEmpty()) {
                return List.of("That isn't a usable seed item.");
            }
            field.setSeed(seed);
            out.add("Crop set to " + BuiltInRegistries.ITEM.getKey(seed.getItem()) + ".");
        }
        if (unassign || hutPos != null) {
            final BlockPos owner = field.getBuildingId();
            if (owner != null) {
                final IBuilding previous = colony.getServerBuildingManager().getBuilding(owner);
                if (previous != null && previous.hasModule(BuildingExtensionsModule.class)) {
                    previous.getFirstModuleOccurance(BuildingExtensionsModule.class).freeExtension(field);
                    out.add("Unassigned from " + describe(previous) + ".");
                } else {
                    field.resetOwningBuilding();
                }
            }
        }
        if (hutPos != null) {
            final IBuilding hut = colony.getServerBuildingManager().getBuilding(hutPos);
            if (hut == null || !hut.hasModule(BuildingExtensionsModule.class)) {
                out.add("No hut that takes fields at " + hutPos.toShortString() + ".");
            } else if (hut.getFirstModuleOccurance(BuildingExtensionsModule.class).assignExtension(field)) {
                out.add("Assigned to " + describe(hut) + ".");
            } else {
                out.add("MineColonies declined assigning it to " + describe(hut) + " (hut has its maximum fields for its level).");
            }
        }
        colony.getServerBuildingManager().markBuildingExtensionsDirty();
        out.add("Field at " + pos.toShortString() + ": crop " + (field.getSeed().isEmpty() ? "none"
            : BuiltInRegistries.ITEM.getKey(field.getSeed().getItem())) + ", stage " + field.getFieldStage()
            + ", " + (field.getBuildingId() == null ? "unassigned" : "assigned to hut at " + field.getBuildingId().toShortString()) + ".");
        return out;
    }

    /** MineColonies dishes ordered best first: food tier, then nutrition, then id. */
    public static List<Item> bestDishes() {
        final List<Item> dishes = new ArrayList<>();
        for (final Item item : BuiltInRegistries.ITEM) {
            if (item instanceof IMinecoloniesFoodItem && item.getDefaultInstance().getFoodProperties(null) != null) {
                dishes.add(item);
            }
        }
        dishes.sort(Comparator.<Item>comparingInt(i -> -((IMinecoloniesFoodItem) i).getTier())
            .thenComparingInt(i -> -nutrition(i))
            .thenComparing(i -> String.valueOf(BuiltInRegistries.ITEM.getKey(i))));
        return dishes;
    }

    private static int nutrition(final Item item) {
        final FoodProperties food = item.getDefaultInstance().getFoodProperties(null);
        return food == null ? 0 : food.nutrition();
    }

    /** Show each restaurant's menu, or set it to the best dishes up to its capacity (cook level x 5). */
    public static List<String> menu(final IColony colony, final boolean best) {
        final List<String> out = new ArrayList<>();
        final List<Item> ranked = best ? bestDishes() : List.of();
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
            if (!COOK.equals(String.valueOf(building.getBuildingType().getRegistryName()))
                || !building.hasModule(RestaurantMenuModule.class)) {
                continue;
            }
            final RestaurantMenuModule module = building.getModule(RestaurantMenuModule.class);
            final int capacity = building.getBuildingLevel() * RestaurantMenuModule.STOCK_PER_LEVEL;
            if (best) {
                final List<Item> wanted = ranked.subList(0, Math.min(capacity, ranked.size()));
                final List<ItemStack> remove = new ArrayList<>();
                for (final ItemStorage current : module.getMenu()) {
                    if (!wanted.contains(current.getItem())) {
                        remove.add(current.getItemStack());
                    }
                }
                remove.forEach(module::removeMenuItem);
                for (final Item dish : wanted) {
                    if (!module.getMenu().contains(new ItemStorage(new ItemStack(dish)))) {
                        module.addMenuItem(new ItemStack(dish));
                    }
                }
            }
            final List<String> names = new ArrayList<>();
            for (final ItemStorage entry : module.getMenu()) {
                final Item item = entry.getItem();
                names.add(BuiltInRegistries.ITEM.getKey(item).getPath()
                    + (item instanceof IMinecoloniesFoodItem food ? " (tier " + food.getTier() + ")" : ""));
            }
            out.add("Restaurant at " + building.getPosition().toShortString() + ", menu " + names.size() + "/" + capacity
                + ": " + String.join(", ", names));
        }
        return out.isEmpty() ? List.of("This colony has no restaurant (cook).") : out;
    }
}
