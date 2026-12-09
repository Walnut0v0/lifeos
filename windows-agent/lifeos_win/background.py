"""Task Scheduler entry, without a console dependency; process/task remain visible."""
import os
from pathlib import Path
import sys
import time
from .platform import atomic


class QuietOutput:
    def write(self, text):
        return len(text)
    def flush(self):
        pass


def run(agent, health, argv):
    previous=(sys.stdout,sys.stderr,sys.argv)
    sys.stdout=sys.stderr=QuietOutput()
    sys.argv=list(argv)
    try:
        health({'phase':'STARTING','at':time.time(),'pid':os.getpid()})
        agent()
        health({'phase':'STOPPED','at':time.time(),'pid':os.getpid()})
        return 0
    except RuntimeError as error:
        duplicate=str(error)=='ALREADY_RUNNING'
        health({'phase':'DUPLICATE_EXIT' if duplicate else 'FAULT','error_type':'RuntimeError','at':time.time(),'pid':os.getpid()})
        return 0 if duplicate else 1
    except Exception as error:
        health({'phase':'FAULT','error_type':type(error).__name__,'at':time.time(),'pid':os.getpid()})
        return 1
    finally:
        sys.stdout,sys.stderr,sys.argv=previous


if __name__=='__main__':
    from .__main__ import main
    home=Path(os.environ['LOCALAPPDATA'])/'LifeOSWindows'
    raise SystemExit(run(main,lambda value:atomic(home/'lifecycle.json',value),['lifeos-background','run','--execute']))
