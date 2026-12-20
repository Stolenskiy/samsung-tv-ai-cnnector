# ADR-0004: SQLite file database for memory and logs

- Status: accepted (user reviewed the architecture, 2026-12-20)
- Date: 2026-12-20
- Deciders: agent (kickoff default: embedded file database, nothing extra running)

## Context

E4 stores preferences, standing instructions, feedback, a request log and imported viewing
history. Nothing extra may have to run (no server, no NAS). The data must survive upgrades for
years, live in `TV_AGENT_HOME/data/` (a Docker volume in stage 3) and work on Windows, macOS and
Linux.

## Decision

SQLite through `org.xerial:sqlite-jdbc` (bundles native libraries for the three OSes, x64 and
arm64) with plain JDBC; one database file `TV_AGENT_HOME/data/tv-agent.db`. The schema-migration
approach is decided in the first E4 spec.

## Alternatives

- H2 file database: pure Java, but its file format changes between versions and needs export and
  import on upgrades; a risk for long-lived personal data.
- JSON/JSONL files: simple to append, but queries ("what did I watch last week", feedback by
  genre) and concurrent writers get awkward.
- PostgreSQL: the owner's stack, but needs a running service, which the constraints rule out.

## Consequences

One small native dependency; the database file can be inspected with any SQLite tool and backed up
by copying. The request log and the preferences share one file.
