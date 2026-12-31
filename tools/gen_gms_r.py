#!/usr/bin/env python3
"""Generate the GMS R classes a Gradle/AAPT build would produce
from each AAR's R.txt, compile them, and jar them as libs/gms-r.jar.

Why: play-services-base / basement code references its own R
classes (com.google.android.gms.base.R, com.google.android.gms.
common.R). A hand-rolled packager merges no AAR resources, so
those classes are absent from the dex — the dex reference sweep
flags them. The R.txt files inside the vendored AARs carry every
symbol and value; generating from them is the real fix, not a
stub: the values are the AARs' own.
"""
import os
import subprocess
import sys
import zipfile

PROJ = os.path.expanduser("~/workspace/works/projects/omnidevient")
JAVAC = os.path.expanduser("~/jdk/bin/javac")
JAR = os.path.expanduser("~/jdk/bin/jar")

# (aar in libs-src/mlkit, package of its R class)
SOURCES = [
    ("play-services-base-18.5.0.aar", "com.google.android.gms.base"),
    ("play-services-basement-18.4.0.aar", "com.google.android.gms.common"),
]
# (aar in libs-src/androidx, package of its R class)
ANDROIDX_SOURCES = [
    ("core-1.13.1.aar", "androidx.core"),
    ("lifecycle-runtime-2.7.0.aar", "androidx.lifecycle.runtime"),
]


def gen_r(aar_path: str, package: str, out_dir: str) -> str:
    with zipfile.ZipFile(aar_path) as z:
        rtxt = z.read("R.txt").decode("utf-8")
    inners = {}
    for line in rtxt.splitlines():
        parts = line.split()
        if len(parts) < 3:
            continue
        if parts[0] == "int[]":
            rtype, name = parts[1], parts[2]
            values = line[line.index("{") + 1:line.index("}")].strip()
            vals = [v.strip() for v in values.split(",") if v.strip()]
            inners.setdefault(rtype, []).append(
                f"    public static final int[] {name} = new int[] {{ {', '.join(vals)} }};"
            )
        elif parts[0] == "int":
            rtype, name, value = parts[1], parts[2], parts[3]
            inners.setdefault(rtype, []).append(
                f"    public static final int {name} = {value};"
            )
    pkg_path = os.path.join(out_dir, *package.split("."))
    os.makedirs(pkg_path, exist_ok=True)
    out = os.path.join(pkg_path, "R.java")
    with open(out, "w") as f:
        f.write(f"package {package};\n\npublic final class R {{\n")
        for rtype, fields in sorted(inners.items()):
            f.write(f"  public static final class {rtype} {{\n")
            for field in fields:
                f.write(field + "\n")
            f.write("  }\n")
        f.write("}\n")
    return out


def main() -> int:
    work = os.path.join(PROJ, "build", "work", "gms-r")
    src_dir = os.path.join(work, "src")
    cls_dir = os.path.join(work, "classes")
    os.makedirs(src_dir, exist_ok=True)
    os.makedirs(cls_dir, exist_ok=True)
    sources = []
    for aar, package in SOURCES:
        aar_path = os.path.join(PROJ, "libs-src", "mlkit", aar)
        sources.append(gen_r(aar_path, package, src_dir))
        print(f"generated R for {package} from {aar}")
    for aar, package in ANDROIDX_SOURCES:
        aar_path = os.path.join(PROJ, "libs-src", "androidx", aar)
        sources.append(gen_r(aar_path, package, src_dir))
        print(f"generated R for {package} from {aar}")
    subprocess.run([JAVAC, "-d", cls_dir] + sources, check=True)
    out_jar = os.path.join(PROJ, "libs", "generated-r.jar")
    if os.path.exists(out_jar):
        os.remove(out_jar)
    subprocess.run([JAR, "cf", out_jar, "-C", cls_dir, "."], check=True)
    print(f"wrote {out_jar} ({os.path.getsize(out_jar)} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
