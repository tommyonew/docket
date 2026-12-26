# Docket

Docket is a small customs filing service in Kotlin and Spring Boot. It takes an invoice, works out UK import duty and VAT, files a declaration with a fake customs office, and follows it until the goods are released.

**Docket files nothing with a real authority.** The customs office is a fake one, made for this project. Invoices, companies and people are invented.

**This is in progress.** So far there are the build with its quality gates, money in whole pence, and the duty rules with an invented tariff for the tests. The real tariff files, the database, the gRPC API and the fake office come next, slice by slice.

[PROGRESS.md](PROGRESS.md) says where the work stands.

`make test` runs every check there is today. On a Mac it needs Java 17 from Homebrew (`brew install openjdk@17`), but no Docker.

## How it is built

Tommy directs a coding agent, Claude Code, and makes the decisions. Claude Code writes the code and the tests.

The work goes in small slices, and a slice is done only when there is evidence for it: its tests were seen failing, before the code existed or with a planted fault, every quality gate is green, and a second agent has reviewed the change without the explanation of the first one. [PROGRESS.md](PROGRESS.md) has the decisions, and `docs/results/` has the saved runs.

## Tariff data

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/).
