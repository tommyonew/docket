# Docket

Docket is a small customs filing service in Kotlin and Spring Boot. It takes an invoice, works out UK import duty and VAT, files a declaration with a fake customs office, and follows it until the goods are released.

The hard part is the way between the two: requests and answers get lost, and nobody knows then whether the declaration arrived. Docket files each one exactly once in the books of the office, or it gives the case to a person.

**Docket never files anything with a real authority.** The customs office is a fake one, made for this project. Invoices, companies and people are invented.

## The demo

With a running Docker:

```bash
git clone https://github.com/tommyonew/docket.git
cd docket
make demo
```

It needs Java 17. On a Mac the Makefile finds the one from Homebrew (`brew install openjdk@17`). Elsewhere, set `JAVA_HOME` first. The first run fetches the libraries and the image of PostgreSQL, so it takes a few minutes. After that it takes about ten seconds.

The demo files one declaration. An invoice with two lines comes in, one of them needs more documents, a person names them, and the service explains every amount. Then the office stores the declaration and loses its answer:

```text
5. The person confirms the total and files. The office stores the declaration, but its answer gets lost.
      service | declaration 1 is now FILING
      office  | DK000000000001: B2, the answer is lost
      service | send order DK000000000001 is tried again in 1 s: the connection broke before an answer came
6. The service does not know whether it arrived. So it asks first, and the office has it.
      service | send order DK000000000001 is now RECEIVED
7. The clock of the office goes on by two minutes, and its notices come.
      service | declaration 1 is now ACCEPTED because of notice n-1
      service | declaration 1 is now RELEASED because of notice n-2
8. The goods are released, with the MRN 26GB00000000000001.
   The books of the office have exactly one entry, although the first answer never came.
```

## What it promises

| Promise | How | What checks it |
| --- | --- | --- |
| Nothing is filed twice. | A declaration has one reference number, made from its own id. After an unclear answer the service asks the office before it sends again. When a day has passed, it does not send again at all. | `make proof`, and tests of the limits in time |
| Nothing that was filed is forgotten. | The filing and the order to send it are stored in one transaction, before the caller gets an answer. | `make proof` |
| A declaration cannot make an illegal move. | Each state is a Kotlin type of its own and has only its own moves. The tables refuse a row that does not fit its state. | A test that runs the compiler on wrong code, and tests with PostgreSQL |
| Every amount can be explained. | The duty rules return their steps, not only a number. | Tests with real tariff files check the rules, and `make proof` checks that the steps lead to the amounts |
| The program does not guess. | A tariff measure without a rule always leads to a person. | Tests with real tariff files |

`make proof` files 200 invented declarations a round, through lost requests, lost answers, wrong error codes, slow requests, and notices that come twice, late or in the wrong order. In every third round the service stands still for three days. Then an audit compares three things: what the caller heard, the tables, and the books of the office. [The saved run](docs/results/proof.md) has the numbers.

`make sabotage` checks the proof itself. It takes away one protection after the other in a copy, and each time a check must turn red.

There is one gap that no client can close: when the computer sleeps for days at the moment between reading the clock and sending, the office can get a declaration twice.

[docs/decisions.md](docs/decisions.md) has three choices and what they cost.

## What it does

- **Duty and VAT with a reason for each amount.** It uses saved files of the real UK tariff for six commodity codes. When a document is missing, a duty goes by weight, or a measure has no rule here, there is no amount, and the answer says what a person must decide first.
- **A gRPC service for a whole invoice.** A caller creates a declaration, approves a code for each line, sees the total and files. The caller sends the total that the person saw, and with another total nothing is filed. A missing number is an error and never 0. The code splits transport and other costs over the lines without losing a penny.
- **Storing in PostgreSQL.** The same request twice gives one declaration. When two people change the same declaration, one of them gets nothing stored.
- **Following the office.** The service reads the notices of the office, stores them first and applies them later, so a crash loses none. One that does not fit changes nothing and goes to a person.
- **One list for a person.** `ListForPerson` has what the service cannot settle alone: declarations that need a broker, filed ones that it does not send again, and notices that do not fit. When the office is away or sends something that is no list of notices, only the log says so. A release waits for its acceptance, and nothing shows when that never comes.
- **A fake customs office that goes wrong.** `make office` starts it alone. The faults come from a seed, so the same declarations meet the same faults again, and it prints which fault hit which declaration.

## What is left out

- No connection to a real authority, and none is planned.
- No sign-in. The service listens on this computer only.
- No duty by weight, no lower rates for goods with a proof of origin, and no other currency than pounds.
- No correction and no cancelling of a declaration that was filed.
- No goods outside the six commodity codes whose tariff files are saved here.

[PROGRESS.md](PROGRESS.md) says where the work stands, and has the decisions behind it.

## Try it by hand

### One line of goods

This needs Java 17, but no Docker. Aluminium tubes from the US, worth £8,000:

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

### The service

This needs a running Docker and [grpcurl](https://github.com/fullstorydev/grpcurl) (`brew install grpcurl`). Start the fake customs office in a window of its own with `make office`. In another one, start an empty database and the service:

```bash
docker run --rm -d --name docket-db -p 127.0.0.1:25432:5432 \
  -e POSTGRES_DB=docket -e POSTGRES_USER=docket -e POSTGRES_PASSWORD=docket postgres:16.16
make run
```

In a third window, send the same tubes as an invoice, and approve a code for the line:

```bash
grpcurl -plaintext -d '{ "request_id": "try-1", "created_by": "Alex Example",
  "invoice": { "reference": "INV-7", "transport_to_border_pence": 0, "costs_after_border_pence": 0,
    "lines": [ { "number": 1, "description": "aluminium tubes", "value_pence": 800000, "origin": "US" } ] } }' \
  127.0.0.1:9090 docket.v1.DeclarationService/CreateDeclaration

grpcurl -plaintext -d '{ "declaration_id": 1, "line": 1, "decision": { "code": "7612100000",
  "documents": ["Y053", "Y956", "Y976"], "approved_by": "Alex Example" } }' \
  127.0.0.1:9090 docket.v1.DeclarationService/ApproveLine
```

The declaration is now `ready` with a total of 217600 pence. The saved tariff file is from an earlier day, so the reply also has a `tariff_warning`, like `make explain`. File it with another total, and the service refuses and names both. With the right one it is `filing`:

```bash
grpcurl -plaintext -d '{ "declaration_id": 1, "confirmed_total_pence": 217600, "filed_by": "Kim Sample" }' \
  127.0.0.1:9090 docket.v1.DeclarationService/FileDeclaration
```

About a second later the log of the service says `send order DK000000000001 is now RECEIVED`. When the office loses something, it says what went wrong and when it tries again. The office accepts the declaration after ten seconds and releases the goods after a minute, and the log names both. Then `GetDeclaration` shows it as `released`, with the MRN that the office gave it. The books of the office are at <http://127.0.0.1:9191/books>.

`GetDeclaration` and `ExplainDeclaration` take `{ "declaration_id": 1 }`, and `ListForPerson` takes `{}`. The service has no sign-in and listens on this computer only. `docker stop docket-db` removes the database with everything in it. Then stop the office too, and always start both empty. A new database starts at number 1 again, and an office that still has these numbers would take a new declaration for a copy. A new office starts its notices at number 1 again, and a database that has read further would miss them.

### The checks

`make test` runs every check that needs no Docker. It uses `jq`, which comes with macOS. The first run needs the network, because Gradle fetches itself and the libraries.

`make verify` adds the tests with a real PostgreSQL. It needs a running Docker, for example [Colima](https://github.com/abiosoft/colima), and starts and removes its own container. Docker fetches the image of PostgreSQL once. When other containers are running, it stops and names them, because two test runs may not fit into the memory. If they only stand by, use `make verify BESIDE=yes`.

`make proof` and `make sabotage` need Docker too. A round takes about 15 seconds, and `make proof SEEDS=3` runs three of them instead of 20. `make sabotage` takes about five minutes.

`make record CODE=7612100000` asks the public tariff service for one code, so it always needs the network. It saves the answer in `tariff/` only when the service made that answer today, in UTC. The service often sends an older page from its cache. Then the command says so and saves nothing, and you can try again later.

## How it is built

Tommy directs a coding agent, Claude Code, and makes the decisions. Claude Code writes the code and the tests.

The work goes in small slices, and a slice is done only when there is evidence for it: its tests were seen failing, before the code existed or with a planted fault, every quality gate is green, and a second agent has reviewed the change without the explanation of the first one. When a slice was merged without a passed review, [PROGRESS.md](PROGRESS.md) says so. It also has the decisions, and `docs/results/` has the saved runs.

## Tariff data

The folder `tariff/` has six saved files, and [SOURCES.md](tariff/SOURCES.md) says where and when each was fetched. They are for a demo and get old, so do not use them for real goods.

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/).
