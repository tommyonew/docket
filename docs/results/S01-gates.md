# S01: every gate seen red once

Run on December 26, 2026 on the Mac mini (Apple M1, 8 GB), in a clone of commit `baa101c`. The faults were planted there and thrown away afterwards.

| Gate | Planted fault | What the gate said |
| --- | --- | --- |
| Compiler | `text as String` on a `String` | `Planted.kt:3:42 Cast is redundant.` and `warnings found and -Werror specified` |
| ktlint | `class  BadFormat` | `Planted.kt:17:7: Unnecessary long whitespace (standard:no-multi-spaces)` |
| Unit and property tests | A property that is false | `Property failed after 1 attempts`, `Repeat this test by using seed -6619449325002284064` |
| `IllegalMovesTest` | The wrong snippet made legal | `expected:<["NO_ELSE_IN_WHEN"]> but was:<[]>` |
| `IllegalMovesTest` | The wrong snippet with another error | `expected:<["NO_ELSE_IN_WHEN"]> but was:<["RETURN_TYPE_MISMATCH"]>` |
| `IllegalMovesTest` | The legal snippet made wrong | `List should be empty but has 1 elements, first being: "NO_ELSE_IN_WHEN"` |
| `SourceRulesTest` | One file with six breaks, one with 301 lines, one in Java | All eight, listed below |
| Kover | A function without a test | `branches covered percentage is 0.000000, but expected minimum is 90`, and the same for lines |
| `check-by-hand.sh` | A signed commit that writes `Money.kt` | `8fe1890, signed by Claude, changes docket-domain/src/main/kotlin/dev/docket/domain/money/Money.kt` |
| `make verify` | Containers of another test run were open | `Another test run has containers open. Start make verify again when it is done.` |

The integration tests need a database, so S06 adds that gate. S02 removed `check-by-hand.sh`, because Claude now writes every file.

```text
fake-office/src/main/java/Planted.java:1 is not Kotlin
fake-office/src/main/kotlin/dev/docket/office/Planted.kt:5 forces a value with !!
fake-office/src/main/kotlin/dev/docket/office/Planted.kt:7 uses GlobalScope
fake-office/src/main/kotlin/dev/docket/office/Planted.kt:9 uses runBlocking outside main
fake-office/src/main/kotlin/dev/docket/office/Planted.kt:11 uses a binary fraction
fake-office/src/main/kotlin/dev/docket/office/Planted.kt:13 reads a system clock
fake-office/src/main/kotlin/dev/docket/office/Planted.kt:15 has an internet address
fake-office/src/main/kotlin/dev/docket/office/Long.kt:301 has more than 300 lines
```

The Kotlin version comes from this command:

```text
$ ./gradlew :docket-service:dependencyInsight --configuration runtimeClasspath --dependency org.jetbrains.kotlin:kotlin-stdlib
org.jetbrains.kotlin:kotlin-stdlib:2.4.21
\--- org.springframework.boot:spring-boot-dependencies:4.2.0
```
