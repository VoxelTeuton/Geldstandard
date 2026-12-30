"""Vergleich im lokalen Android-Emulator. Die Stromwerte von Android sind simuliert."""
import argparse
import os
import re
import statistics
import subprocess
import threading
import time
from pathlib import Path


def messen():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("engine", choices=["rust", "filament"])
    p.add_argument("log", type=Path)
    p.add_argument("--seconds", type=int, default=15)
    p.add_argument("--serial", required=True)
    p.add_argument("--port", type=int, default=5037)
    p.add_argument("--pid", type=int, required=True, help="PID des lokalen QEMU-Prozesses")
    p.add_argument("--gpu", type=Path, help="fdinfo-Datei mit drm-engine-gfx in ns")
    p.add_argument("--power", type=Path, help="Optionale Leistungsaufnahme der ganzen Host-GPU in µW")
    args = p.parse_args()
    adb = ["adb", "-P", str(args.port), "-s", args.serial, "shell"]
    if not re.fullmatch("emulator-[0-9]+", args.serial) or subprocess.check_output(
        adb + ["getprop", "ro.kernel.qemu"], text=True
    ).strip() != "1":
        p.error("Nur ein lokaler Android-Emulator wird unterstützt")
    if not 5 <= args.seconds <= 120:
        p.error("Die Messdauer muss zwischen 5 und 120 Sekunden liegen")
    proc = Path("/proc") / str(args.pid)
    if "qemu-system" not in (proc / "comm").read_text():
        p.error("Die PID gehört nicht zu QEMU")
    if args.gpu and args.gpu.parent != proc / "fdinfo":
        p.error("Der GPU-Zähler muss zum Emulatorprozess gehören")
    tick = os.sysconf("SC_CLK_TCK")

    def sample():
        cpu = sum(map(int, (proc / "stat").read_text().split()[13:15])) / tick
        gfx = 0
        if args.gpu:
            gfx = int(re.search(r"drm-engine-gfx:\s*(\d+) ns", args.gpu.read_text())[1])
        watts = int(args.power.read_text()) / 1e6 if args.power else 0
        return time.monotonic(), cpu, gfx, watts

    # SurfaceFlinger behält die Layer derselben App über mehrere Testläufe.
    subprocess.run(adb + ["dumpsys", "SurfaceFlinger", "--timestats", "-clear"],
                   check=True, stdout=subprocess.DEVNULL)
    samples = [sample()]
    stop = threading.Event()

    def monitor():
        while not stop.wait(.2):
            samples.append(sample())

    monitor_thread = threading.Thread(target=monitor)
    target = "de.teutonstudio.zentralbank.ab" + args.engine
    test = "de.teutonstudio.zentralbank.spielbrett.EngineVergleichTest"
    cmd = adb + ["am", "instrument", "-w", "-e", "class", test, "-e", "seconds",
                 str(args.seconds), target + ".test/androidx.test.runner.AndroidJUnitRunner"]
    with args.log.open("x") as log, subprocess.Popen(cmd, stdout=subprocess.PIPE, text=True) as run:
        monitor_thread.start()
        try:
            for line in run.stdout:
                log.write(line)
                m = re.match(r"AB phase (\w+) elapsed=(\d+) cpu=(\d+)", line)
                if m:
                    # Der Test meldet die Phase unmittelbar nach dem Messfenster.
                    # Auf beiden Seiten 0,5 s für Meldung und Abtastung abschneiden.
                    end = time.monotonic()
                    duration = int(m[2]) / 1000
                    window = [s for s in samples if end-duration+.5 < s[0] < end-.5]
                    if not window or window[-1][0] - window[0][0] < duration - 2:
                        raise ValueError("Host-Messung unvollständig")
                    a, b = window[0], window[-1]
                    dt = b[0] - a[0]
                    msg = f"HOST {m[1]} seconds={dt:.3f} cpu={(b[1]-a[1])/dt:.4f}"
                    if args.gpu:
                        msg += f" gfx_ms_s={(b[2]-a[2])/dt/1e6:.3f}"
                    if args.power:
                        msg += f" card_W={statistics.mean(s[3] for s in window):.3f}"
                    print(msg, file=log)
                    print(line.strip(), msg, flush=True)
                if line.startswith("AB end"):
                    log.flush()
        finally:
            stop.set()
            monitor_thread.join()
    if run.returncode or "OK (1 test)" not in args.log.read_text().splitlines():
        raise SystemExit("Fehler im Test, siehe " + str(args.log))


if __name__ == "__main__":
    messen()
