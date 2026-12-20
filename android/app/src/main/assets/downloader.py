"""Private pipe for the foreground receiver. Each command gets a fresh yt-dlp CLI context."""
import json
import os
import signal
import sys

archive, marker = sys.argv[1:]
sys.argv = [archive]
sys.path[0] = archive

# A pause must stop any FFmpeg / JS child as well as the Python interpreter.
os.setsid()
signal.signal(signal.SIGTERM, lambda *_: os.killpg(os.getpgrp(), signal.SIGKILL))

# Keep the control pipe out of child processes and interactive prompts.
commands = os.fdopen(os.dup(0), encoding="utf-8")
with open(os.devnull, "rb") as devnull:
    os.dup2(devnull.fileno(), 0)

import yt_dlp
import yt_dlp.extractor.youtube

# Build the extractor registry and import dependencies without resolving any link.
with yt_dlp.YoutubeDL({"quiet": True}):
    pass
print(marker + "ready", flush=True)

for line in commands:
    args = json.loads(line)
    try:
        yt_dlp.main(args)
        status = 0
    except SystemExit as exit:
        status = exit.code or 0
        if isinstance(status, str):
            print(status, file=sys.stderr)
            status = 1
    print("\n" + marker + str(status), flush=True)

