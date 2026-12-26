# Docket

Docket is a small customs filing service in Kotlin and Spring Boot. It takes an invoice, works out UK import duty and VAT, files a declaration with a fake customs office, and follows it until the goods are released.

**Docket files nothing with a real authority.** The customs office is a fake one, made for this project. Invoices, companies and people are invented.

**This is in progress.** So far there is the build with its quality gates. The duty rules, the database, the gRPC API and the fake office come next, slice by slice.

- [SPEC.md](SPEC.md) says what gets built.
- [PLAN.md](PLAN.md) has the slices, and [PROGRESS.md](PROGRESS.md) says where the work stands.
- [CLAUDE.md](CLAUDE.md) has the working rules for Claude Code.

`make test` runs every check there is today. On a Mac it needs Java 17 from Homebrew (`brew install openjdk@17`), but no Docker.

## Tariff data

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/).
