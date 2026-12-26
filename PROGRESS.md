# Progress
Now: S02
Waiting for Tommy: nothing

| Slice | Date | Commit | Decisions |
| --- | --- | --- | --- |
| S01 | 2026-12-26 | `d1fa2b3` | Spring Boot 4.2.0 sets Kotlin 2.4.21. 4.2.1 is out, but the spec asks for 4.2.0.<br>ktlint runs as its own program without a Gradle plugin, in the style `intellij_idea`, which follows the Kotlin coding conventions.<br>`IllegalMovesTest` uses `kotlin-compiler-embeddable`, for tests only. Tommy agreed.<br>`docket-domain` uses explicit API mode, so every declaration there says `public` or `internal`, also in the by-hand files.<br>Only a file `*Configuration.kt` outside the domain may read the system clock. Main code has no Java and no URL, not even a local one.<br>A merge that Claude signs must take a by-hand file unchanged from the side that changed it. Replaced in S02: Claude writes these files too, so the by-hand check is gone.<br>For S06: `SourceRulesTest` does not look for `now()` in SQL yet. Add it with the first SQL constant. |
