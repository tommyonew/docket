# Docket

Docket is going to be a small customs filing service in Kotlin and Spring Boot. The plan: it takes an invoice, works out UK import duty and VAT, files a declaration with a fake customs office, and follows it until the goods are released.

**This is in progress.** The part that works out duty and VAT is done, and you can try it on the command line. The part that stores declarations is done too, but so far only the tests use it. There is no service to call yet, and nothing is sent to an office.

**Docket will never file anything with a real authority.** The customs office will be a fake one, made for this project. Invoices, companies and people are invented.

## What works today

- **Explaining an amount.** `make explain` works out the duty and the VAT on one line of goods and gives the reason for each amount. It uses saved files of the real UK tariff for six commodity codes.
- **Saying when a person must decide.** When a document is missing, a duty goes by weight, or a measure has no rule here, there is no amount. The answer says what a person must decide first.
- **Duty rules for a whole invoice.** The code splits transport and other costs over several lines without losing a penny. So far only the tests use it with more than one line.
- **The states of a declaration.** From draft to released, each state has only its own moves, so code that files a draft or accepts twice does not compile. A test runs the compiler on files with wrong moves.
- **Storing a declaration in PostgreSQL.** The same request twice gives one declaration. When two people change the same declaration, one of them gets nothing stored. Filing writes the new state, the order to send it and the history in one transaction, or nothing at all. The tables refuse a row that does not fit its state, whoever writes it. So far only the tests use the store.

## Still to come

- a gRPC API
- the fake customs office, filing with it, and reading its notices
- a demo that runs from the invoice to the release of the goods

[PROGRESS.md](PROGRESS.md) says where the work stands, and has the decisions behind it.

## Try it

On a Mac this needs Java 17 from Homebrew (`brew install openjdk@17`), but no Docker. Aluminium tubes from the US, worth £8,000:

```bash
make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053,Y956,Y976
```

The answer has every amount with its reason. Duty is £480.00 and VAT is £1,696.00. It also lists the reliefs that nobody claimed, and the tariff file with its date.

A tariff file has the measures of the day on which it was fetched. For a later day the answer has a warning that the tariff may have changed since then. An earlier day is refused, because measures that had ended by then are not in the file.

Name only `Y053`, and there is no amount at all, only what a person must decide first:

```text
$ make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053 ON=2026-12-26
7612100000: Collapsible tubular containers
Goods worth £8,000.00 from US, on 2026-12-26
Documents named: Y053

A person must decide first:
- Import control of fluorinated greenhouse gases: name one of the documents 9066, Y926, Y956, Y986. Each is a legal statement.
- Import control of fluorinated greenhouse gases: name one of the documents 9066, Y123, Y124, Y926, Y976, Y986. Each is a legal statement.

Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/7612100000, fetched on 2026-12-26
Contains public sector information licensed under the Open Government Licence v3.0.
```

`make test` runs every check that needs no Docker. It uses `jq`, which comes with macOS. Both commands need the network only the first time, when Gradle fetches itself and the libraries.

`make verify` adds the tests with a real PostgreSQL. It needs a running Docker, for example [Colima](https://github.com/abiosoft/colima), and starts and removes its own container. When other containers are running, it stops and names them, because two test runs may not fit into the memory. If they only stand by, use `make verify BESIDE=yes`.

`make record CODE=7612100000` asks the public tariff service for one code. It saves the answer in `tariff/` only when the service made that answer today, in UTC. The service often sends an older page from its cache. Then the command says so and saves nothing, and you can try again later.

## How it is built

Tommy directs a coding agent, Claude Code, and makes the decisions. Claude Code writes the code and the tests.

The work goes in small slices, and a slice is done only when there is evidence for it: its tests were seen failing, before the code existed or with a planted fault, every quality gate is green, and a second agent has reviewed the change without the explanation of the first one. When a slice was merged without a passed review, [PROGRESS.md](PROGRESS.md) says so. It also has the decisions, and `docs/results/` has the saved runs.

## Tariff data

The folder `tariff/` has six saved files, and [SOURCES.md](tariff/SOURCES.md) says where and when each was fetched. They are for a demo and get old, so do not use them for real goods.

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/).
