"""Build an optional local Simply TV variant of Home Helper v1.2.4.

Usage: python -B webos/home-hold.py path/to/original-arm.ipk [--wake-intro]

Requires the upstream git checkout at build/webos/helper-upstream-124,
Zig 0.14.1 (the official ziglang wheel under build/webos/helper-compiler),
and Node. The installed package ID is unchanged for in-place rollback.
Nothing is installed or started on the TV by this script.
"""
import gzip
import hashlib
import io
import os
from pathlib import Path
import runpy
import struct
import subprocess
import sys
import tarfile

HERE = Path(__file__).resolve().parent
BUILD = HERE.parent / "build" / "webos"
UPSTREAM = BUILD / "helper-upstream-124"
WORK = BUILD / "helper-home-hold"
WAKE_INTRO = "--wake-intro" in sys.argv[2:]
DEST = BUILD / ("home-helper-wake-intro.ipk" if WAKE_INTRO else "home-helper-home-hold.ipk")
REVISION = "dd60013431dd671901590542309566d0e4c6fa22"
ZIG = BUILD / "helper-compiler" / "ziglang" / ("zig.exe" if os.name == "nt" else "zig")
WAKE = runpy.run_path(str(HERE / "quick-wake.py"))
CONTROLLER = WAKE["CONTROLLER"]
RELAY = CONTROLLER.rsplit("/", 1)[0] + "/relay"


def env():
    return dict(os.environ, TEMP=str(WORK), TMP=str(WORK), TMPDIR=str(WORK),
                ZIG_GLOBAL_CACHE_DIR=str(BUILD / "helper-zig-global"),
                ZIG_LOCAL_CACHE_DIR=str(BUILD / "helper-zig-local"))


def upstream(name):
    return subprocess.check_output(["git", "-C", str(UPSTREAM), "show", REVISION + ":" + name])


def replace(source, pairs):
    for old, new in pairs:
        if source.count(old) != 1:
            raise ValueError("Unexpected Home Helper release near " + old[:60])
        source = source.replace(old, new)
    return source


# The release filter still owns all event pass-through, interruption and
# emergency logic. Only its Magic Home action can be deferred. IR never calls
# this routine. Keep the monotonic timer separate from event timestamps as
# those may use wall time. A queued release wins over a late timer.
GESTURE = r"""
#define SIMPLY_HOLD_MS 550
struct simply_press {
 int enabled, pending, clock;
 uint64_t received, stamp;
};
static void simply_command(struct simply_press *p, char c) {
 if(c=='H'||c=='h') p->enabled=(c=='H');
 if(c=='D'||c=='E'||c=='T'||c=='Q'||c=='H'||c=='h') p->pending=0;
}
static const char *simply_result(struct simply_press *p, int held) {
 p->pending=0;
 return held ? "HOME_HOLD\n" : "HOME\n";
}
static const char *simply_edge(struct simply_press *p, int action, int value,
                               int clock, uint64_t stamp, uint64_t received) {
 if(action==OPEN_HOME) {
  if(!p->enabled) return "HOME\n";
  if(!p->pending) {
   p->pending=1;
   p->clock=clock;
   p->received=received;
   p->stamp=stamp;
  }
 } else if(action==DROP && value==0 && p->pending) {
  int valid=clock!=INVALID_TIME && clock==p->clock && stamp>=p->stamp;
  int held=valid ? stamp-p->stamp>=SIMPLY_HOLD_MS :
                   received>=p->received && received-p->received>=SIMPLY_HOLD_MS;
  return simply_result(p,held);
 }
 return NULL;
}
static const char *simply_timeout(struct simply_press *p, uint64_t now) {
 if(!p->pending || now<p->received || now-p->received<SIMPLY_HOLD_MS) return NULL;
 return simply_result(p,1);
}
"""


def relay_source(original):
    # Honour RELEASE and generation guards before either action. Do not
    # expire a gesture in the middle of a full batch with unread events.
    src = original.decode()
    return replace(src, [
        ("static int timed_home(", GESTURE + "\nstatic int timed_home("),
        ("struct filter f={0},irf={0};", "struct simply_press gesture={0};\n struct filter f={0},irf={0};"),
        ("power_command(b[i]);keymap_command", "simply_command(&gesture,b[i]);power_command(b[i]);keymap_command"),
        ("uint64_t received=0;", "int drained=1;\n uint64_t received=0;"),
        ("{reason=26;break;}for(int i=", "{reason=26;break;}drained=n<sizeof e;for(int i="),
        ('int a=timed_home(&f,&magic_clock,e+i,NULL,ms());',
         'uint64_t edge_time=ms();int a=timed_home(&f,&magic_clock,e+i,NULL,edge_time);'),
        (r'if(a==OPEN_HOME){if(report("HOME\n")<0)break;continue;}', r"""
if(e[i].type==1 && e[i].code==773 && a!=PASS) {
 if(stop)break;
 const char *message=simply_edge(&gesture,a,e[i].value,magic_clock,f.last,edge_time);
 if(message && report("%s",message)<0)break;
 continue;
}
"""),
        ("\n }\n if(output_failed)reason=30;", r"""
 if(drained && gesture.pending && !stop && !output_failed && !generation_cancelled) {
  uint64_t tick=ms();
  if(tick-last<=2000 && generation_current()) {
   const char *message=simply_timeout(&gesture,tick);
   if(message && report("%s",message)<0)break;
  }
 }
 }
 if(output_failed)reason=30;"""),
    ]).encode()


def controller_source(fast):
    # Reuse the release's fenced launch path, including checks after a
    # deferred close. The optional parameter never goes to a different app.
    src = replace(fast.decode(), [
        ("function launchHome(reason, done) {", "function launchHome(reason, done, held) {"),
        ("var params; // plain launch: the target app needs no special parameters",
         "var destination = target();\n      var params = held && destination === 'uk.plexpoint.simplytv' ? {simplyTVAction:'quickSettings'} : undefined;"),
        ("launch(target(), function (ok, known) {", "launch(destination, function (ok, known) {"),
        ("if (line === 'HOME' || line === 'IRHOME')", "if (line === 'HOME' || line === 'HOME_HOLD' || line === 'IRHOME')"),
        ("if (line === 'HOME') {\n        cancelIrHome();\n        openHome(worker);",
         "if (line === 'HOME' || line === 'HOME_HOLD') {\n        cancelIrHome();\n        openHome(worker, line === 'HOME_HOLD');"),
        ("function openHome(worker) {", """function syncSimplyHold(worker) {
  if (!worker || !ready || stopping || stopRequested || worker.exited || worker.watchdogKill || worker.reason !== undefined) return;
  var on = homeControl.enabled() && target() === 'uk.plexpoint.simplytv';
  if (!!worker.simplyHold === on) return;
  worker.simplyHold = on;
  worker.stdin.write(on ? 'H' : 'h');
}
function openHome(worker, held, fallback) {"""),
        ("  suppressReturnUntil = 0;\n  launching = true;\n  launchHome('home', function (ok) {", """  suppressReturnUntil = 0;
  launching = true;
  // An overlay isn't a Home presentation. Leave the card underneath alone.
  var simply = 'uk.plexpoint.simplytv';
  if (held && !fallback && target() === simply && lastForeground !== simply) {
    launch(simply + '.panel', function (ok, known) {
      launching = false;
      // Never race a slow launch. Only fall back on explicit rejection,
      // and re-check relay ownership and the target before doing so.
      if (!ok && known && target() === simply && lastForeground !== simply)
        openHome(worker, true, true);
    });
    return;
  }
  launchHome('home', function (ok) {"""),
        ("worker.stdin.write(homeControl.enabled() ? 'E' : 'D');",
         "worker.stdin.write(homeControl.enabled() ? 'E' : 'D');\n        syncSimplyHold(worker);"),
        ("  homeControl.sync();\n  publishStatus(true);",
         "  homeControl.sync();\n  syncSimplyHold(child);\n  publishStatus(true);"),
        ("if (!ok && child === worker) worker.stdin.end();\n  });\n}\nvar timer",
         "if (!ok && child === worker) worker.stdin.end();\n  }, held);\n}\nvar timer"),
    ]).encode()
    if WAKE_INTRO:
        # The power callback is separate from remote handling. Retain the
        # original app-exit logic, launch guards and ordinary Home behaviour.
        hook = (HERE / "wake-intro.js").read_text(encoding="utf8")
        src = replace(src.decode(), [
            ("function launchHome(reason, done, held) {",
             "function launchHome(reason, done, held, wakeCycle) {"),
            ("var screenWatch = require('./screen-watch')(",
             hook + "\nvar screenWatch = require('./screen-watch')("),
            ("  var wakingInput = waitingForPower && !stopping && power.settledActive;",
             "  var wakingInput = waitingForPower && !stopping && power.settledActive;\n"
             "  simplyPower(p, power, wakingInput);"),
            ("      homeLaunchPending = true;",
             """      if (reason === 'simply-wake') {
        if (destination !== 'uk.plexpoint.simplytv' || !simplyCycle ||
            wakeCycle !== simplyCycle || !homeControl.enabled() || liveStop(false)) {
          if (done) done(true);
          return;
        }
        params = {simplyTVAction:'wake',wakeId:simplyCycle.id};
      }
      homeLaunchPending = true;"""),
        ]).encode()
    subprocess.run(["node", "--check"], input=src, check=True)
    return src


def compile_arm():
    WORK.mkdir(exist_ok=True, parents=True)
    if subprocess.check_output([str(ZIG), "version"], env=env()).strip() != b"0.14.1":
        raise ValueError("Expected upstream Zig 0.14.1")
    for f in ["relay/relay.c", "relay/filter.c", "relay/filter.h", "relay/startup.h",
              "app/lock.h", "app/stop-generation.h"]:
        (WORK / f).parent.mkdir(exist_ok=True)
        (WORK / f).write_bytes(upstream(f))

    def build(name):
        path = WORK / name
        subprocess.run([str(ZIG), "cc", "-target", "arm-linux-musleabi", "-Os", "-static", "-s",
                        "relay/relay.c", "relay/filter.c", "-o", name], cwd=WORK, env=env(), check=True)
        return path.read_bytes()

    baseline = build("stock")
    source = WORK / "relay/relay.c"
    source.write_bytes(relay_source(source.read_bytes()))
    return baseline, build("hold")


def verify_arm(data):
    if (data[:7] != b"\x7fELF\x01\x01\x01" or struct.unpack_from("<HH", data, 16) != (2, 40)
            or struct.unpack_from("<I", data, 36)[0] != 0x05000200):
        raise ValueError("Not a 32-bit little-endian ARM EABI5 soft-float executable")
    base = struct.unpack_from("<I", data, 28)[0]
    size, count = struct.unpack_from("<HH", data, 42)
    if any(struct.unpack_from("<I", data, base+i*size)[0] in (2, 3) for i in range(count)):
        raise ValueError("Expected static ARM executable")
    if b"HOME_HOLD\n" not in data:
        raise ValueError("Missing Home hold event")


def payload(ipk):
    if ipk[:8] != b"!<arch>\n":
        raise ValueError("Invalid IPK")
    pos = 8
    while pos < len(ipk):
        header = ipk[pos:pos+60]
        size = int(header[48:58])
        if header[:16].strip().rstrip(b"/") == b"data.tar.gz":
            return pos, ipk[pos+60:pos+60+size]
        pos += 60+size+size%2
    raise ValueError("Missing payload")


def package(fast, baseline, hold):
    verify_arm(hold)
    pos, data = payload(fast)
    out = io.BytesIO()
    with tarfile.open(fileobj=io.BytesIO(data)) as src, tarfile.open(
            fileobj=out, mode="w", format=tarfile.GNU_FORMAT) as dst:
        if src.extractfile(RELAY).read() != baseline:
            raise ValueError("Recompiled upstream relay differs from official package")
        updates = {RELAY: hold, CONTROLLER: controller_source(src.extractfile(CONTROLLER).read())}
        for member in src:
            file = src.extractfile(member) if member.isfile() else None
            if member.name in updates:
                file = io.BytesIO(updates[member.name])
                member.size = len(updates[member.name])
            dst.addfile(member, file)
    blob = gzip.compress(out.getvalue(), mtime=0)
    with tarfile.open(fileobj=io.BytesIO(data)) as old, tarfile.open(fileobj=io.BytesIO(blob)) as new:
        if old.getnames() != new.getnames() or any(old.getnames().count(f) != 1 for f in updates):
            raise ValueError("Archive layout changed")
        for before in old:
            after = new.getmember(before.name)
            if any(getattr(before, k) != getattr(after, k) for k in ("type","mode","uid","gid","linkname","mtime")):
                raise ValueError("Metadata changed for " + before.name)
            if before.isfile():
                expected = updates[before.name] if before.name in updates else old.extractfile(before).read()
                if new.extractfile(after).read() != expected:
                    raise ValueError("Unexpected file content for " + before.name)
    return (fast[:pos+48] + str(len(blob)).ljust(10).encode() + fast[pos+58:pos+60] +
            blob + b"\n"*(len(blob)%2) + fast[pos+60+len(data)+len(data)%2:])


if __name__ == "__main__":
    fast = WAKE["build"](Path(sys.argv[1]).read_bytes())
    result = package(fast, *compile_arm())
    DEST.write_bytes(result)
    print("Verified local Home hold package", DEST, hashlib.sha256(result).hexdigest())
