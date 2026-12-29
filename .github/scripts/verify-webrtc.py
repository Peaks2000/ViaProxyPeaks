"""Check WebRTC build provenance and the payload ViaProxyPeaks ships."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile


REPO = "Peaks2000/webrtc-java"
BRANCH = "webrtc/m159"
WORKFLOW = f"{REPO}/.github/workflows/webrtc-m159.yml"
BASE = Path(__file__).resolve().parents[2] / "vendor/maven"
LOCK = BASE / "webrtc.lock.json"
BUNDLE = BASE / "webrtc.sigstore.json"
MODULE = "webrtc-java-peaks"
VERSION = "1.0.4-m159"
MAVEN = BASE / "dev/kastle/webrtc" / MODULE / VERSION
NATIVES = {
    "linux-x86_64": "libwebrtc-java-linux-x86_64.so",
    "linux-aarch64": "libwebrtc-java-linux-aarch64.so",
    "macos-aarch64": "libwebrtc-java-macos-aarch64.dylib",
    "windows-x86_64": "webrtc-java-windows-x86_64.dll",
    "windows-aarch64": "webrtc-java-windows-aarch64.dll",
}


def require(ok, reason):
    if not ok:
        raise SystemExit(reason)


def entries(jar):
    names = [item.filename for item in jar.infolist() if not item.is_dir()]
    require(len(set(names)) == len(names), f"Duplicate ZIP entry in {jar.filename}")
    return set(names)


def verify_attestation(path, record):
    result = subprocess.check_output([
        "gh", "attestation", "verify", str(path), "--repo", REPO,
        "--bundle", str(BUNDLE), "--signer-workflow", WORKFLOW,
        "--source-ref", f"refs/heads/{BRANCH}", "--source-digest", record["commit"],
        "--deny-self-hosted-runners", "--format", "json",
    ])
    runs = {item["verificationResult"]["statement"]["predicate"]["runDetails"]["metadata"]
            ["invocationId"].split("/attempts/")[0] for item in json.loads(result)}
    require(runs == {record["run"]}, f"Wrong signing run for {path.name}")


def check_jar(path, platform, mod):
    with zipfile.ZipFile(path) as original:
        names = entries(original)
        if platform:
            require(names == {"META-INF/MANIFEST.MF", NATIVES[platform]},
                    f"Wrong native contents in {path.name}")
            if platform.startswith("linux-"):
                elf = original.read(NATIVES[platform])
                expected = {"linux-x86_64": 62, "linux-aarch64": 183}
                require(elf[:6] == b"\x7fELF\x02\x01" and int.from_bytes(elf[18:20], "little") == expected[platform],
                        f"Wrong Linux ELF architecture in {path.name}")
            elif platform.startswith("windows-"):
                dll = original.read(NATIVES[platform])
                pe = int.from_bytes(dll[60:64], "little")
                machine = int.from_bytes(dll[pe + 4:pe + 6], "little")
                expected = {"windows-x86_64": 0x8664, "windows-aarch64": 0xAA64}
                require(dll[:2] == b"MZ" and dll[pe:pe + 4] == b"PE\0\0" and machine == expected[platform],
                        f"Wrong Windows DLL architecture in {path.name}")
            elif platform == "macos-aarch64":
                dylib = original.read(NATIVES[platform])
                require(dylib[:8] == bytes.fromhex("cffaedfe0c000001"),
                        f"Wrong macOS Mach-O architecture in {path.name}")
        else:
            require("dev/kastle/webrtc/PeerConnectionFactory.class" in names,
                    "Missing Java wrapper")
        if mod is not None:
            # The fat JAR has a single manifest and module descriptor for all dependencies.
            for name in names - {"META-INF/MANIFEST.MF", "module-info.class"}:
                require(mod.read(name) == original.read(name), f"Modified WebRTC payload at {name}")


def verify(mod=None, attest=False):
    record = json.loads(LOCK.read_text())
    require(record["repository"] == REPO and record["branch"] == BRANCH,
            "WebRTC inputs must come from the Peaks2000/webrtc-java M159 branch")
    require(re.fullmatch("[0-9a-f]{40}", record["commit"]), "Invalid source commit")
    files = {f"{MODULE}-{VERSION}.jar": ""}
    files.update({f"{MODULE}-{VERSION}-{p}.jar": p for p in NATIVES})
    require(record["sha256"].keys() == files.keys() == {p.name for p in MAVEN.glob("*.jar")},
            "Expected one Java wrapper and exactly five native classifiers")
    if mod is not None:
        packaged = entries(mod)
        native = {n for n in packaged if n.endswith((".so", ".dll", ".dylib")) and ("webrtc" in n.lower() or "datachannel" in n.lower())}
        require(native == set(NATIVES.values()), "Unexpected WebRTC native libraries")
        with zipfile.ZipFile(MAVEN / f"{MODULE}-{VERSION}.jar") as wrapper:
            expected = {n for n in entries(wrapper) if n.startswith("dev/kastle/webrtc/")}
        require(expected == {n for n in packaged if n.startswith("dev/kastle/webrtc/")},
                "Unexpected WebRTC classes")
        for path in (LOCK, BUNDLE):
            require(mod.read("META-INF/" + path.name) == path.read_bytes(),
                    f"Incorrect packaged {path.name}")
    for name, platform in files.items():
        path = MAVEN / name
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        require(digest == record["sha256"][name], f"SHA-256 mismatch for {name}")
        if attest:
            verify_attestation(path, record)
        check_jar(path, platform, mod)
        print(digest, name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--attest", action="store_true", help="verify signed provenance with gh")
    parser.add_argument("--mod", type=Path, help="compare the proxy JAR to vendored files")
    args = parser.parse_args()
    if args.mod:
        with zipfile.ZipFile(args.mod) as jar:
            verify(jar, args.attest)
        print(hashlib.sha256(args.mod.read_bytes()).hexdigest(), args.mod.name)
    else:
        verify(attest=args.attest)
