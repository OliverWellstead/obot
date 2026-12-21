"""Run dataminer as `python3 -m dataminer`."""

import sys

from .cli import main

if __name__ == "__main__":
    sys.exit(main())
