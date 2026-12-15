# Changelog

## 1.1.1

- Preserve already-forced external chunks when first acquiring claims, and retain tracked chunks while any selected colony needs them.
- Player caretaker access defaults to NONE on new installations; owners/operators can opt in through server config. Existing explicit settings are unchanged.
- Limit declared Minecraft and NeoForge compatibility to the intended 1.21.1 / 21.1.x target.
- Document installation, compatibility, creative commands, integration limits and safe removal.

## 1.1.0

- Colony days keep advancing when the daylight cycle is off: `advanceDayMinutes` (default 20) counts a
  new day for kept-active colonies, as a sunrise would. Without it, MineColonies' "once per day" work
  stalls; for example a farmer works each field only once per colony day.
- `/colonycaretaker newday <colony>` advances a colony's day on demand.
- `/colonycaretaker field <colony> <x y z> [seed <item>] [assign <hut x y z> | unassign]` and
  `/caretaker field ...`: set a field's crop and assign it to a farmer hut, as the scarecrow and hut
  windows do.
- `status` shows the colony day and whether days are being advanced.

## 1.0.0

First release.
- Keep listed colonies ACTIVE with nobody online, and force-load their claimed chunks.
- `/caretaker` commands for colony owners and managers: status, feed, cure, heal, buildings,
  build/upgrade, research, restaurant menu, and an optional stock hook.
- `/colonycaretaker` operator commands for any colony.
