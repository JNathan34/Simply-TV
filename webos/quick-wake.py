"""Build a local timing-only variant of the MIT-licensed Home Helper v1.2.4.

Input is the unmodified official ARM package downloaded by HomeHelper.ps1.
The webOS app ID and version stay the same for in-place update and rollback.
No remote, controller permission, power settings or boot registration changes.
"""
import gzip
import hashlib
import io
from pathlib import Path
import subprocess
import sys
import tarfile

RELEASE = "6da943eaa62c6adfc94ccacc523ab7e8dec7697f056320f8794faaf384cbc291"
CONTROLLER = "usr/palm/applications/io.github.theogal.homehelper/native.js"


def quick_wake(source):
    # Use the short debounce only after a wake. Preserve the 1.5 s LG Home
    # check for app exits and the guard against two launches in three seconds.
    changes = [
        (b"resumeSettleUntil = now + 3000;", b"resumeSettleUntil = now + 450;"),
        (b"now - lgHomeSince >= 1500", b"now - lgHomeSince >= (resumeSettleUntil ? 180 : 1500)"),
        (b"resumeGuardUntil = monotonic() + 5000;", b"resumeSettleUntil = 0;\n    resumeGuardUntil = monotonic() + 5000;"),
    ]
    for old, new in changes:
        if source.count(old) != 1:
            raise ValueError("Unrecognised Home Helper timing policy")
        source = source.replace(old, new)
    subprocess.run(["node", "--check"], input=source, check=True)
    return source


def update_payload(data):
    output = io.BytesIO()
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as src, tarfile.open(
        fileobj=output, mode="w", format=tarfile.GNU_FORMAT
    ) as dst:
        if src.getnames().count(CONTROLLER) != 1:
            raise ValueError("Unexpected app payload")
        for member in src:
            content = src.extractfile(member) if member.isfile() else None
            if member.name == CONTROLLER:
                content = io.BytesIO(quick_wake(content.read()))
                member.size = len(content.getvalue())
            dst.addfile(member, content)
    result = gzip.compress(output.getvalue(), mtime=0)
    with tarfile.open(fileobj=io.BytesIO(data)) as old, tarfile.open(fileobj=io.BytesIO(result)) as new:
        if old.getnames() != new.getnames():
            raise ValueError("Archive layout changed")
        for before in old:
            after = new.getmember(before.name)
            if any(getattr(before, k) != getattr(after, k) for k in ("type", "mode", "uid", "gid", "linkname")):
                raise ValueError(f"Metadata changed for {before.name}")
            if before.isfile() and before.name != CONTROLLER:
                if old.extractfile(before).read() != new.extractfile(after).read():
                    raise ValueError(f"Unexpected content change in {before.name}")
    return result


def build(ipk):
    if hashlib.sha256(ipk).hexdigest() != RELEASE:
        raise ValueError("Expected the original Home Helper 1.2.4 release")
    # An IPK is an ar archive. Copy all other entries exactly as published.
    output = bytearray(ipk[:8])
    pos, changed = 8, False
    while pos < len(ipk):
        header = ipk[pos:pos + 60]
        size = int(header[48:58])
        data = ipk[pos + 60:pos + 60 + size]
        pos += 60 + size + size % 2
        if header[:16].strip().rstrip(b"/") == b"data.tar.gz":
            data = update_payload(data)
            header = header[:48] + str(len(data)).ljust(10).encode() + header[58:]
            changed = True
        output.extend(header + data + b"\n" * (len(data) % 2))
    if not changed:
        raise ValueError("Missing app payload")
    return output


if __name__ == "__main__":
    original = Path(sys.argv[1])
    dest = Path(__file__).resolve().parents[1] / "build/webos/home-helper-quick-wake.ipk"
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(build(original.read_bytes()))
    print("Verified quick wake package", dest)
