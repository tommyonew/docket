# S04: what the saved tariff files say

Run on December 26, 2026 on the Mac mini (Apple M1, 8 GB). The files and their hashes are in [tariff/SOURCES.md](../../tariff/SOURCES.md).

## Every measure that counts for goods from the US

Read from the saved files with `jq`, without the Kotlin reader. 6113000000 is a heading and has no measures.

| Code | Type | Measure | Duty | Accepted documents for each condition code |
| --- | --- | --- | --- | --- |
| 7612100000 | 103 | Third country duty | 6.00 % | – |
| 7612100000 | 117 | Suspension - goods for certain categories of ships, boats and other vessels and for drilling or production platforms | 0.00 % | B: C990 |
| 7612100000 | 119 | Airworthiness tariff suspension | 0.00 % | C: C119 |
| 7612100000 | 724 | Import control of fluorinated greenhouse gases | – | B: 9066, Y053, Y054, Y926, Y986; C: 9066, Y926, Y956, Y986; H: 9066, Y123, Y124, Y926, Y976, Y986 |
| 7612100000 | 305 | Value added tax | 20.00 % | – |
| 6113009000 | 103 | Third country duty | 12.00 % | – |
| 6113009000 | 117 | Suspension - goods for certain categories of ships, boats and other vessels and for drilling or production platforms | 0.00 % | B: C990 |
| 6113009000 | 305 | Value added tax (VATZ) | 0.00 % | – |
| 6113009000 | 305 | Value added tax | 20.00 % | – |
| 6113001000 | 103 | Third country duty | 8.00 % | – |
| 6113001000 | 117 | Suspension - goods for certain categories of ships, boats and other vessels and for drilling or production platforms | 0.00 % | B: C990 |
| 6113001000 | 305 | Value added tax (VATZ) | 0.00 % | – |
| 6113001000 | 305 | Value added tax | 20.00 % | – |
| 0207541000 | 410 | Veterinary control | – | B: C084, N853, Y930 |
| 0207541000 | 103 | Third country duty | 92.00 GBP / 100 kg | – |
| 0207541000 | 750 | Import control of organic products | – | B: C644, Y929 |
| 0207541000 | 305 | Value added tax (VATZ) | 0.00 % | – |
| 8518290010 | 103 | Third country duty | 0.00 % | – |
| 8518290010 | 109 | Supplementary unit | p/st | – |
| 8518290010 | 119 | Airworthiness tariff suspension | 0.00 % | C: C119 |
| 8518290010 | 305 | Value added tax (VATZ) | 0.00 % | – |
| 8518290010 | 305 | Value added tax | 20.00 % | – |

- The aluminium tubes need three documents, one for each condition code of the control. One document can serve several codes.
- The full answer of the tariff also lists the combinations of documents that open this control: `9066`, `Y926` or `Y986` alone, or `Y053` or `Y054` with `Y956` and one of `Y123`, `Y124` and `Y976`. “One document for each condition code” allows the same ones. All 512 selections of the nine documents were compared, and none differs.
- Poultry has no standard VAT rate, only the zero rate with the code `VATZ`.
- The loudspeakers have had a measure of type 109 since April 16, 2026. It asks for the number of pieces. Docket has no rule for it, so a person decides.

## `make explain` without a network

Each call ran twice with the same output: with `./gradlew --offline`, and as a plain Java program in a sandbox of macOS that refuses every network call.

```text
$ make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053,Y956,Y976 ON=2026-12-26
7612100000: Collapsible tubular containers
Goods worth £8,000.00 from US, on 2026-12-26
Documents named: Y053, Y956, Y976

Value                                £8,000.00  from the invoice
Share of transport                       £0.00  transport to the border, split over the lines by their value
Customs value                        £8,000.00  value + share of transport
Duty                                   £480.00  6% of the customs value, rounded to a whole penny with half a penny up, which is a choice of this project
Share of costs after the border          £0.00  costs after the border, split in the same way
VAT value                            £8,480.00  customs value + duty + share of costs after the border
VAT                                  £1,696.00  20% of the VAT value, rounded to a whole penny with half a penny up, which is a choice of this project
Duty and VAT together                £2,176.00

Not claimed, because only a person can say that it applies:
- Suspension - goods for certain categories of ships, boats and other vessels and for drilling or production platforms
- Airworthiness tariff suspension

Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/7612100000, fetched on 2026-12-26
Contains public sector information licensed under the Open Government Licence v3.0.
```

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

```text
$ make explain CODE=0207541000 ORIGIN=US VALUE=1000 ON=2026-12-26
0207541000: Boneless
Goods worth £1,000.00 from US, on 2026-12-26

A person must decide first:
- 0 standard VAT rates count for this origin and day, but it must be exactly one.
- Veterinary control: name one of the documents C084, N853, Y930. Each is a legal statement.
- The duty is 92.00 GBP / 100 kg. Only a percentage can be calculated.
- Import control of organic products: name one of the documents C644, Y929. Each is a legal statement.

Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/0207541000, fetched on 2026-12-26
Contains public sector information licensed under the Open Government Licence v3.0.
```

```text
$ make explain CODE=8518290010 ORIGIN=US VALUE=1000 ON=2026-12-26
8518290010: For use in civil aircraft
Goods worth £1,000.00 from US, on 2026-12-26

A person must decide first:
- Supplementary unit (type 109) counts for these goods, and there is no rule for it.

Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/8518290010, fetched on 2026-12-26
Contains public sector information licensed under the Open Government Licence v3.0.
```

```text
$ make explain CODE=6113000000 ORIGIN=US VALUE=1000 ON=2026-12-26
6113000000: Garments, made up of knitted or crocheted fabrics of heading 5903, 5906 or 5907
Goods worth £1,000.00 from US, on 2026-12-26

A person must decide first:
- This is a heading, which is a group of codes. A declaration needs one of its codes.

Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/6113000000, fetched on 2026-12-26
Contains public sector information licensed under the Open Government Licence v3.0.
```

## Another day than the day of the file

Added on December 27, 2026. A file has only the measures of the day on which it was fetched. For a later day there is a warning:

```text
$ make explain CODE=6113001000 ORIGIN=US VALUE=1000 ON=2026-12-27
6113001000: Of knitted or crocheted fabrics of heading 5906
Goods worth £1,000.00 from US, on 2026-12-27

Warning: the tariff may have changed since it was fetched on 2026-12-26, so this answer can be wrong.

Value                                £1,000.00  from the invoice
Share of transport                       £0.00  transport to the border, split over the lines by their value
Customs value                        £1,000.00  value + share of transport
Duty                                    £80.00  8% of the customs value, rounded to a whole penny with half a penny up, which is a choice of this project
Share of costs after the border          £0.00  costs after the border, split in the same way
VAT value                            £1,080.00  customs value + duty + share of costs after the border
VAT                                    £216.00  20% of the VAT value, rounded to a whole penny with half a penny up, which is a choice of this project
Duty and VAT together                  £296.00

Not claimed, because only a person can say that it applies:
- Suspension - goods for certain categories of ships, boats and other vessels and for drilling or production platforms
- VAT zero rate (VATZ)

Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/6113001000, fetched on 2026-12-26
Contains public sector information licensed under the Open Government Licence v3.0.
```

An earlier day is refused, with exit code 2. After this line come the messages of Gradle and make about a program that failed:

```text
$ make explain CODE=6113001000 ORIGIN=US VALUE=1000 ON=2026-12-25
There is no answer for 2026-12-25. The tariff file of 6113001000 was fetched on 2026-12-26, and measures that ended before then are not in it. Ask for 2026-12-26 or a later day.
```

## The day of the six files

The service answers from a cache, and its header `Date` says when it made the answer. The script did not look at that when it recorded the six files. A check on December 27, 2026, shows that all six answers were made on December 26, 2026, so their day is right: the header of the first one was kept, and on December 27 the cache still had the other five, the same byte for byte.

| Code | The service made the answer at (UTC) |
| --- | --- |
| 7612100000 | 2026-12-26 05:34 |
| 6113009000 | 2026-12-26 12:54 |
| 6113001000 | 2026-12-26 09:35 |
| 0207541000 | 2026-12-26 11:33 |
| 8518290010 | 2026-12-26 05:37 |
| 6113000000 | 2026-12-26 15:33 |

Since then the script saves nothing when the answer was not made today:

```text
$ tools/record-tariff.sh 6113000000
The service made this answer on 'Sat, 26 Dec 2026 15:33:11 GMT', and today is Sun, 27 Dec 2026 in UTC. Nothing was saved. Try again later.
```

## How the first two results were made

The table is the output of this `jq` program for each saved file:

```jq
.areas as $areas | .code as $code | .measures[]
| select((.area == "US" or (($areas[.area] // []) | index("US"))) and ((.excluded | index("US")) | not))
| [$code, .typeId, .description + (if .additionalCode then " (\(.additionalCode.code))" else "" end), .duty,
   ([.conditions[] | select(.document)] | group_by(.code)
     | map("\(.[0].code): \(map(.document) | sort | join(", "))") | join("; "))]
| join(" | ")
```

The comparison of the 512 selections needs the full answer, which is not saved here. `curl` fetches it from the address in SOURCES.md, and its hash is there too:

```python
import json, itertools
d=json.load(open("full.json"))
r={(x["type"],x["id"]):x for x in d["included"]}
g=r[("measure_condition_permutation_group","20232830-n/a")]
combos=[{r[("measure_condition",c["id"])]["attributes"]["document_code"] for c in r[("measure_condition_permutation",p["id"])]["relationships"]["measure_conditions"]["data"]} for p in g["relationships"]["permutations"]["data"]]
groups={}
for c in r[("measure","20232830")]["relationships"]["measure_conditions"]["data"]:
    a=r[("measure_condition",c["id"])]["attributes"]
    if a["document_code"]: groups.setdefault(a["condition_code"],set()).add(a["document_code"])
codes=sorted(set().union(*groups.values())); n=bad=0
for k in range(len(codes)+1):
    for s in map(set,itertools.combinations(codes,k)):
        n+=1; bad += all(s&x for x in groups.values()) != any(c<=s for c in combos)
print(len(codes),"codes,",n,"selections of documents,",bad,"where our rule and the list of the tariff differ")
```

```text
9 codes, 512 selections of documents, 0 where our rule and the list of the tariff differ
```
