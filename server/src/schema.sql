PRAGMA foreign_keys=ON;
PRAGMA journal_mode=WAL;
CREATE TABLE IF NOT EXISTS users(name TEXT PRIMARY KEY, hash TEXT NOT NULL, admin INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS spaces(slug TEXT PRIMARY KEY,name TEXT NOT NULL,labels TEXT DEFAULT '[]',revision INTEGER DEFAULT 1);
CREATE TABLE IF NOT EXISTS members(w TEXT REFERENCES spaces ON DELETE CASCADE,u TEXT REFERENCES users,manager INTEGER DEFAULT 0,PRIMARY KEY(w,u));
CREATE TABLE IF NOT EXISTS invites(code TEXT PRIMARY KEY,w TEXT REFERENCES spaces ON DELETE CASCADE,until INTEGER);
CREATE TABLE IF NOT EXISTS sessions(key TEXT PRIMARY KEY,u TEXT REFERENCES users,w TEXT REFERENCES spaces ON DELETE CASCADE,until INTEGER);
CREATE TABLE IF NOT EXISTS pairs(key TEXT PRIMARY KEY,code TEXT UNIQUE,w TEXT REFERENCES spaces ON DELETE CASCADE,u TEXT REFERENCES users,until INTEGER);
CREATE TABLE IF NOT EXISTS tasks(id INTEGER PRIMARY KEY AUTOINCREMENT,w TEXT REFERENCES spaces ON DELETE CASCADE,body TEXT NOT NULL,deleted INTEGER DEFAULT 0);
CREATE INDEX IF NOT EXISTS tasks_by_space ON tasks(w,deleted);
CREATE TABLE IF NOT EXISTS credits(task INTEGER REFERENCES tasks ON DELETE CASCADE,round INTEGER,u TEXT REFERENCES users,stamp INTEGER,PRIMARY KEY(task,round));
CREATE TABLE IF NOT EXISTS pictures(id TEXT PRIMARY KEY,w TEXT REFERENCES spaces ON DELETE CASCADE,u TEXT REFERENCES users,stamp INTEGER,full BLOB,thumb BLOB);
CREATE TABLE IF NOT EXISTS requests(w TEXT REFERENCES spaces ON DELETE CASCADE,u TEXT REFERENCES users,key TEXT,hash TEXT,reply TEXT,stamp INTEGER,PRIMARY KEY(w,u,key));

-- Capture the facts behind each credit once, including pre-upgrade completions.
CREATE TABLE IF NOT EXISTS work_log(
 task INTEGER, round INTEGER, facts TEXT NOT NULL,
 PRIMARY KEY(task,round), FOREIGN KEY(task,round) REFERENCES credits ON DELETE CASCADE
);
CREATE VIEW IF NOT EXISTS missing_log AS
 SELECT task, c.round, json_object('title',body->'title','creator',body->'creator',
 'created',body->'created','labels',body->'labels','context',body->'context',
 'reward',body->'reward','screenshot',body->'screenshot','pinned',body->'pinned') facts
 FROM credits c JOIN tasks t ON t.id=c.task
 WHERE NOT EXISTS (SELECT 1 FROM work_log l WHERE l.task=c.task AND l.round=c.round);
INSERT INTO work_log SELECT * FROM missing_log;
CREATE TABLE IF NOT EXISTS rulepacks(w TEXT PRIMARY KEY REFERENCES spaces ON DELETE CASCADE,body TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS profiles(w TEXT REFERENCES spaces ON DELETE CASCADE,u TEXT REFERENCES users,
 avatar TEXT DEFAULT '', signature TEXT DEFAULT '', badge TEXT DEFAULT '', PRIMARY KEY(w,u));
CREATE TABLE IF NOT EXISTS reactions(task INTEGER,round INTEGER,u TEXT REFERENCES users,kind TEXT,
 PRIMARY KEY(task,round,u),FOREIGN KEY(task,round) REFERENCES credits ON DELETE CASCADE);
CREATE TABLE IF NOT EXISTS milestones(id INTEGER PRIMARY KEY AUTOINCREMENT,w TEXT REFERENCES spaces ON DELETE CASCADE,u TEXT REFERENCES users,stamp INTEGER,title TEXT);

-- Game activity is independent of revision-based board reads and completion credits.
CREATE TABLE IF NOT EXISTS activity(
 seq INTEGER PRIMARY KEY AUTOINCREMENT, w TEXT NOT NULL REFERENCES spaces ON DELETE CASCADE,
 stamp INTEGER NOT NULL, kind TEXT NOT NULL, actor TEXT NOT NULL, honor TEXT NOT NULL,
 task INTEGER NOT NULL REFERENCES tasks ON DELETE CASCADE, title TEXT NOT NULL, creator TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS activity_by_space ON activity(w,seq);
CREATE INDEX IF NOT EXISTS activity_by_task ON activity(task);
CREATE TABLE IF NOT EXISTS game_visits(
 w TEXT REFERENCES spaces ON DELETE CASCADE, u TEXT REFERENCES users,
 seen INTEGER NOT NULL, stamp INTEGER NOT NULL, PRIMARY KEY(w,u)
);
