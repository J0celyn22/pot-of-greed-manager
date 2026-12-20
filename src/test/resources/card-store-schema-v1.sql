CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)
CREATE TABLE fetch_log (key TEXT PRIMARY KEY, status INTEGER NOT NULL, epoch TEXT NOT NULL, fetched_at INTEGER NOT NULL)
CREATE TABLE card (passcode INTEGER PRIMARY KEY, name_en TEXT NOT NULL, join_kind INTEGER NOT NULL)
CREATE TABLE artwork (image_id INTEGER PRIMARY KEY, passcode INTEGER NOT NULL REFERENCES card(passcode), number INTEGER NOT NULL, UNIQUE (passcode, number))
CREATE TABLE konami (konami_id INTEGER PRIMARY KEY, passcode INTEGER NOT NULL REFERENCES card(passcode), position INTEGER NOT NULL)
CREATE TABLE konami_answer (konami_id INTEGER PRIMARY KEY, passcode INTEGER NOT NULL)
CREATE TABLE card_name (passcode INTEGER NOT NULL REFERENCES card(passcode), language TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (passcode, language)) WITHOUT ROWID
CREATE TABLE card_set (passcode INTEGER NOT NULL REFERENCES card(passcode), set_code TEXT NOT NULL, PRIMARY KEY (passcode, set_code)) WITHOUT ROWID
CREATE TABLE card_fact (passcode INTEGER NOT NULL REFERENCES card(passcode), key TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY (passcode, key)) WITHOUT ROWID
CREATE TABLE print_code (set_code TEXT NOT NULL, suffix TEXT NOT NULL, konami_id INTEGER NOT NULL, PRIMARY KEY (set_code, suffix)) WITHOUT ROWID
CREATE INDEX print_code_konami ON print_code(konami_id)
