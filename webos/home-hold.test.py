"""Validate the built IPK against the publisher's original, using isolated fixtures.
Usage: python -B webos/home-hold.test.py path/to/original-arm.ipk [--wake-intro]
"""
import io
import os
import re
from pathlib import Path
import runpy
import subprocess
import sys
import tarfile

HERE = Path(__file__).resolve().parent
mod = runpy.run_path(str(HERE / "home-hold.py"))
work, upstream, zig = mod["WORK"], mod["upstream"], str(mod["ZIG"])


def run(args, cwd=work):
    subprocess.run(args, check=True, env=mod["env"](), cwd=cwd)


def unpack(ipk):
    pos, data = mod["payload"](ipk)
    with tarfile.open(fileobj=io.BytesIO(data)) as tar:
        content = {f.name: tar.extractfile(f).read() for f in tar if f.isfile()}
        for name in (mod["RELAY"], mod["CONTROLLER"]):
            assert tar.getmember(name).mode & 0o444
        assert tar.getmember(mod["RELAY"]).mode & 0o111
    return ipk[:pos], content


def verify(ipk):
    fast = mod["WAKE"]["build"](ipk)
    meta, original = unpack(ipk)
    after, updated = unpack(mod["DEST"].read_bytes())
    assert meta == after and original.keys() == updated.keys()
    assert {f for f in original if original[f]!=updated[f]} == {mod["RELAY"],mod["CONTROLLER"]}
    relay = updated[mod["RELAY"]]
    mod["verify_arm"](relay)
    assert relay == (work / "hold").read_bytes()
    assert updated[mod["CONTROLLER"]] == mod["controller_source"](unpack(fast)[1][mod["CONTROLLER"]])
    assert (work / "relay/relay.c").read_bytes()==mod["relay_source"](upstream("relay/relay.c"))
    for name in ("relay/filter.c","relay/filter.h","relay/startup.h","app/lock.h","app/stop-generation.h"):
        assert (work/name).read_bytes() == upstream(name)
    print("PASS: IPK control, modes, all files except relay/native.js identical, static ARM EABI5 soft float", flush=True)
    return updated[mod["CONTROLLER"]]


def controller_tests(js):
    # Use the actual packaged controller with upstream fake hardware, time,
    # app inventory, storage and service calls. Node already provides polyfills.
    tests = work / "tests"
    tests.mkdir(exist_ok=True)
    (work / "app/native.js").write_bytes(js)
    (work / "app/compat-runtime.js").write_text("// Host Node\n")
    names = subprocess.check_output(["git","-C",str(mod["UPSTREAM"]),"ls-tree","-r","--name-only",
                                     mod["REVISION"],"app"]).decode().splitlines()
    for name in names:
        if name.count("/")==1 and name.endswith(".js") and name!="app/native.js":
            (work/name).write_bytes(upstream(name))
    for name in ("storage-fixture.cjs","test-home-control.cjs","test-controller-target.cjs",
                 "test-runtime-policy.cjs","test-power-policy.cjs","test-screen-policy.cjs"):
        (tests/name).write_bytes(upstream("tests/"+name))
    harness = tests / "test-controller-target.cjs"
    with harness.open("ab") as out:
        out.write(b"\nconst wakeIntro="+(b"true" if mod['WAKE_INTRO'] else b"false")+b";\n")
        out.write(b"\n"+(HERE/"home-hold.fixture.cjs").read_bytes())
    run(["node","--test","--test-reporter=spec",*map(str,sorted(tests.glob("test-*.cjs")))])


def native_tests():
    relay = work / "relay"
    src = (relay/"relay.c").read_text()
    (relay/"gesture.h").write_text(src[src.index("enum event_clock {"):src.index("static int find_device(")])
    (relay/"test_hold.c").write_bytes((HERE/"home-hold.test.c").read_bytes())
    for name in ("test_hold","test_filter","test_keymap","test_startup",
                 "test_relay_ir","test_relay_keys","test_relay_startup","test_relay_watchdog"):
        if name!="test_hold":
            (relay/(name+".c")).write_bytes(upstream("relay/"+name+".c"))
        files=[name+".c"] + ([] if name=="test_startup" else ["filter.c"])
        if sys.platform!="linux" and name.startswith("test_relay_"):
            # The four Linux-specific tests include POSIX-only syscall mocks.
            run([zig,"cc","-target","arm-linux-musleabi","-static","-w","-O1","-UNDEBUG",*files,"-o",str(work/name)],relay)
            print("ARM compile only:",name,flush=True)
        else:
            exe=work/(name+(".exe" if os.name=="nt" else ""))
            run([zig,"cc","-O1","-UNDEBUG",*files,"-o",str(exe)],relay)
            run([str(exe)])



def windows_event_tests():
    # The actual relay's non-OS logic is exercised with the release's fake
    # event sources. Stub out only the Linux-specific headers and file APIs
    # in this test directory. Nothing here is linked into the IPK.
    src = work / "relay"
    t = work / "windows-host-test"
    t.mkdir(exist_ok=True)
    head = (HERE / "home-hold.fixture.h").read_text()
    for name in ("filter.h","filter.c","startup.h"):
        (t/name).write_bytes((src/name).read_bytes())

    def no_posix(source):
        return re.sub(r"^#include <.*>\s*$","",source,flags=re.M)

    relay = no_posix((src/"relay.c").read_text())
    relay = relay.replace('#include "../app/stop-generation.h"', '')
    relay = relay.replace('#include "../app/lock.h"',no_posix((work/"app/lock.h").read_text()))
    (t/"relay.c").write_text(relay)

    def check(name,source,*args):
        filename = t / (name+".c")
        filename.write_text(head+"\n"+no_posix(source))
        exe=t/(name+".exe")
        run([zig,"cc","-O1","-UNDEBUG","-w",str(filename),"filter.c","-o",str(exe)],t)
        for arg in [None,*args]:
            run([str(exe)]+([arg] if arg else []),t)

    check("test_relay_ir",(src/"test_relay_ir.c").read_text(),"off-on","overflow-taps","overflow-press","overflow-emergency")
    check("test_relay_keys",(src/"test_relay_keys.c").read_text())
    start="""
#define open(...) (-1)
#define close(...) (-1)
#define flock(...) (-1)
#define write(fd,ptr,count) ((ssize_t)(count))
"""
    check("test_relay_startup",start+(src/'test_relay_startup.c').read_text())
    magic=(src/'test_relay_keys.c').read_text()
    begin=magic.index('static const int script[][2]=')
    end=magic.index('#define STEPS',begin)
    magic=magic[:begin]+"""
static const int script[][2]={
 {'c','H'},{773,1},{773,0},
 /* Timer fires before release, despite repeats. */
 {773,1},{773,2},{773,2},{773,2},{773,2},{773,2},{773,2},{773,2},{773,0},
 /* Backstop: release lands on the first tick after the threshold. */
 {773,1},{'c','P'},{'c','P'},{'c','P'},{'c','P'},{'c','P'},{773,0},
 {412,1},{412,0},
 /* A rapid triple still exits on its final release. */
 {773,1},{773,0},{773,1},{773,0},{773,1},{773,0}
};
"""+magic[end:]
    magic=magic[:magic.index("int main(void)")]+r"""
int main(void) {
 char* args[]={"relay",NULL};
 assert(relay_main(1,args)==27 && step==STEPS && !grabbed);
 assert(emitted[773]==0 && emitted[412]==2);
 out[outlen]=0;
 const char *expected[]={"HOME","HOME_HOLD","HOME_HOLD","BACK_DOWN","BACK_UP","HOME","HOME","EXIT 27",NULL};
 int n=0;
 for(char *line=strtok(out,"\n");line;line=strtok(NULL,"\n")) {
  if(!strncmp(line,"DEVICE ",7)||!strcmp(line,"READY")||!strcmp(line,"P"))continue;
  assert(expected[n] && !strcmp(expected[n],line));
  n++;
 }
 assert(!expected[n]);
 puts("PASS: simulated event loop emits tap, timer hold, release hold, Back and triple exit exactly once each");
}
"""
    check("test_relay_simply",magic)

if __name__=="__main__":
    controller_tests(verify(Path(sys.argv[1]).read_bytes()))
    native_tests()
    if os.name=="nt":
        windows_event_tests()
