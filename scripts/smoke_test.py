#!/usr/bin/env python3
"""Boot a headless NeoForge server with MineColonies and Colony Caretaker, then check it.

Run from the repository root (CI does this). It starts `./gradlew runServer`, waits for the server to
finish loading, drives it over RCON, then stops it and inspects the logs and generated files.

The caller must have accepted the Minecraft EULA by writing run/eula.txt (the CI workflow does this).
It needs no colony and no player, so it covers boot, compatibility and a fresh config. It does not
cover colony or permission behaviour. See RELEASING.md.
"""
import os
import re
import secrets
import socket
import struct
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path.cwd()
RUN = ROOT / "run"
LOG = ROOT / "smoke-server.log"
RCON_PORT = 25575
BOOT_TIMEOUT = 15 * 60
STOP_TIMEOUT = 120

failures = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what, flush=True)
    if not ok:
        failures.append(what)


class Rcon:
    def __init__(self, port, password):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=30)
        self._send(1, 3, password)
        rid, _ = self._recv()
        if rid == -1:
            raise RuntimeError("RCON authentication failed")

    def _send(self, rid, kind, body):
        data = struct.pack("<ii", rid, kind) + body.encode() + b"\x00\x00"
        self.sock.sendall(struct.pack("<i", len(data)) + data)

    def _recv(self):
        size = struct.unpack("<i", self._read(4))[0]
        data = self._read(size)
        rid = struct.unpack("<i", data[:4])[0]
        return rid, data[8:-2].decode(errors="replace")

    def _read(self, n):
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise ConnectionError("RCON connection closed")
            buf += chunk
        return buf

    def command(self, text):
        self._send(2, 2, text)
        return self._recv()[1]


def find_config():
    found = sorted(ROOT.rglob("colonycaretaker-server.toml"))
    return found[0] if found else None


def check_mixin_targets():
    """Check the members our mixins target still exist in MineColonies' Colony class.

    A fresh server never loads Colony (it needs a colony, which needs a player), so Mixin never applies
    there and a runtime check can't see a rename. Our injector uses require = 0, so a rename would be
    silently skipped. This catches it by inspecting the real MineColonies jar instead.
    """
    jars = sorted(Path.home().joinpath(".gradle").rglob("minecolonies-*-snapshot.jar"))
    jars = [j for j in jars if "sources" not in j.name]
    if not jars:
        check(False, "found the MineColonies jar to inspect")
        return
    out = subprocess.run(["javap", "-p", "-cp", str(jars[0]), "com.minecolonies.core.colony.Colony"],
                         capture_output=True, text=True)
    members = out.stdout
    check(out.returncode == 0, f"inspected com.minecolonies.core.colony.Colony in {jars[0].name}")
    check(re.search(r"\bupdateState\(\)", members) is not None, "mixin target Colony#updateState() exists")
    check(re.search(r"\bboolean isDirty;", members) is not None, "shadowed field Colony.isDirty exists")
    check(re.search(r"\bclaimData;", members) is not None, "accessor target Colony.claimData exists")
    check(re.search(r"\bint day;", members) is not None, "accessor target Colony.day exists")


def main():
    if not (RUN / "eula.txt").exists():
        sys.exit("run/eula.txt is missing; accept the EULA before running this script")

    password = secrets.token_hex(16)
    (RUN / "server.properties").write_text(
        "\n".join([
            "enable-rcon=true",
            f"rcon.port={RCON_PORT}",
            f"rcon.password={password}",
            "online-mode=false",
            "spawn-protection=0",
            "view-distance=4",
            "simulation-distance=4",
            "level-type=minecraft\\:flat",
            "motd=colony-caretaker smoke test",
            "",
        ])
    )

    gradlew = "gradlew.bat" if os.name == "nt" else "./gradlew"
    with open(LOG, "w") as log:
        server = subprocess.Popen(
            [gradlew, "runServer", "--no-daemon", "--console=plain"],
            stdout=log, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
        )

        try:
            deadline = time.time() + BOOT_TIMEOUT
            booted = False
            while time.time() < deadline and server.poll() is None:
                if re.search(r"Done \([0-9.]+s\)!", LOG.read_text(errors="replace")):
                    booted = True
                    break
                time.sleep(5)
            check(booted, "server finished loading (\"Done\")")
            if not booted:
                return

            rcon = Rcon(RCON_PORT, password)
            reply = rcon.command("colonycaretaker status 999")
            check("colonycaretaker: No colony 999." in reply, f"operator command replies for a missing colony ({reply!r})")
            reply = rcon.command("colonycaretaker newday 999")
            check("colonycaretaker: No colony 999." in reply, f"newday replies for a missing colony ({reply!r})")
            reply = rcon.command("minecolonies colony list")
            check("Unknown" not in reply and "Incorrect" not in reply, f"MineColonies commands are present ({reply!r})")

            check(find_config() is not None, "server config was generated")

            try:
                rcon.command("stop")
            except ConnectionError:
                pass
        finally:
            try:
                server.wait(timeout=STOP_TIMEOUT)
            except subprocess.TimeoutExpired:
                server.kill()
                check(False, "server stopped cleanly after `stop`")

    text = LOG.read_text(errors="replace")
    check("[colonycaretaker] loaded" in text, "mod loaded")
    check(not re.search(r"colonycaretaker.*(ERROR|Exception)|(ERROR|Exception).*colonycaretaker", text, re.I),
          "no colonycaretaker errors in the log")
    check(not re.search(r"InvalidMixinException|MixinApplyError|Mixin apply failed", text), "no mixin errors in the log")
    check(server.returncode == 0, f"server exited cleanly (exit code {server.returncode})")

    check_mixin_targets()

    config = find_config()
    if config is None:
        print("files under run/ (depth<=3):", sorted(str(p.relative_to(ROOT)) for p in RUN.glob("*"))
              + sorted(str(p.relative_to(ROOT)) for p in RUN.glob("*/*")))
    else:
        body = config.read_text()
        check(re.search(r"keepActiveColonies\s*=\s*\[\s*\]", body) is not None, "default: no colonies kept active")
        check(re.search(r'playerAccess\s*=\s*"NONE"', body) is not None, "default: playerAccess = NONE")
        check(re.search(r'stockHookFile\s*=\s*""', body) is not None, "default: stock hook off")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:  # report, still fail the job
        failures.append(f"unexpected error: {exc!r}")
        print(f"FAIL unexpected error: {exc!r}", flush=True)
    print(f"\n{len(failures)} failure(s)")
    sys.exit(1 if failures else 0)
