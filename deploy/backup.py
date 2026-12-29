"""Create a consistent, private SQLite backup, including all screenshots."""
import argparse
import os
from pathlib import Path
import sqlite3

parser = argparse.ArgumentParser()
parser.add_argument('output', type=Path)
parser.add_argument('--database', type=Path, default=Path('/var/lib/blockboard/board.sqlite'))
args = parser.parse_args()
os.umask(0o077)
with args.output.open('xb'):
    pass
with sqlite3.connect(args.database.resolve().as_uri() + '?mode=ro', uri=True) as source:
    with sqlite3.connect(args.output) as dest:
        source.backup(dest)
        if dest.execute('pragma integrity_check').fetchall() != [('ok',)]:
            raise RuntimeError("Integrity check failed")
        if dest.execute('pragma foreign_key_check').fetchone() is not None:
            raise RuntimeError("Foreign key check failed")
        print('Snapshot checked:', args.output.stat().st_size, 'bytes')
