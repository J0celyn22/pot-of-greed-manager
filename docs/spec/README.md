# Specs: where each document lives

A document lives in **one repo only**; the other repo has a pointer here (decided by the owner, 20/12/2026).

| Document                         | Repo             | Path                                       | Role                                                          |
|----------------------------------|------------------|--------------------------------------------|---------------------------------------------------------------|
| `mobile-display.md`              | Android (Mobile) | `docs/spec/mobile-display.md`              | Result sheet, marks, Single/Binder, settings of the phone app |
| `mobile-card-database.md`        | Android (Mobile) | `docs/spec/mobile-card-database.md`        | The phone's card database: sources, schema, update rules      |
| `mobile-export.md`               | Android (Mobile) | `docs/spec/mobile-export.md`               | Desktop to Mobile export contract (older)                     |
| `mobile-recognition-fallback.md` | Android (Mobile) | `docs/spec/mobile-recognition-fallback.md` | Recognition fallback (name, then print code), outside V1      |

Everything else in this folder is canonical here, including `ouichelist.md` and `card-database.md`.
