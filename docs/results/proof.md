# The proof run

Made with `make proof SEEDS=20` on a Mac mini (Apple M1, 8 GB). It took five minutes. The tables are as the run wrote them.

20 rounds, 4000 declarations, commit 03ce7c5<br>
2026-12-30, Mac OS X aarch64, Java 17.0.21.1, PostgreSQL 16.16 in a container

| Seed | Three days stopped | Declarations | In the books | With a person | Findings | Seconds |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | no | 200 | 182 | 0 | 0 | 13 |
| 2 | no | 200 | 184 | 0 | 0 | 15 |
| 3 | yes | 200 | 155 | 18 | 0 | 11 |
| 4 | no | 200 | 181 | 0 | 0 | 13 |
| 5 | no | 200 | 180 | 0 | 0 | 16 |
| 6 | yes | 200 | 166 | 17 | 0 | 13 |
| 7 | no | 200 | 176 | 0 | 0 | 16 |
| 8 | no | 200 | 179 | 0 | 0 | 13 |
| 9 | yes | 200 | 143 | 21 | 0 | 10 |
| 10 | no | 200 | 179 | 0 | 0 | 16 |
| 11 | no | 200 | 183 | 0 | 0 | 17 |
| 12 | yes | 200 | 157 | 25 | 0 | 9 |
| 13 | no | 200 | 170 | 0 | 0 | 14 |
| 14 | no | 200 | 172 | 0 | 0 | 18 |
| 15 | yes | 200 | 164 | 18 | 0 | 14 |
| 16 | no | 200 | 180 | 0 | 0 | 17 |
| 17 | no | 200 | 183 | 0 | 0 | 16 |
| 18 | yes | 200 | 161 | 22 | 0 | 10 |
| 19 | no | 200 | 180 | 0 | 0 | 10 |
| 20 | no | 200 | 186 | 0 | 0 | 19 |

| What happened | How often |
| --- | --- |
| B1, the request is lost | 194 |
| B2, the answer is lost | 221 |
| B3, the request is slow and comes later | 227 |
| B4, the answer is 500 and nothing is stored | 239 |
| B5, the answer is 500 although the declaration is stored | 225 |
| B6, a notice will come twice | 357 |
| B7, released will come before accepted | 334 |
| B8, a notice will come hours later | 359 |
| a second copy is refused | 166 |
| released | 3291 |
| refused by the office | 170 |
| never filed, because a broker must decide | 418 |
| filed, and then given to a person after the 24 hours | 121 |

"In the books" counts the declarations that the office has. What is missing there was never filed, or a person has it, because the office had never heard of it when the service asked after three days. A finding is something that the audit does not accept.

## The proof can fail

`make sabotage` on the same commit. Each patch takes away one protection, in a copy.

| Patch | What the audit or the golden test says |
| --- | --- |
| None | green |
| X1, each try after the first one gets a new reference number | A2: the books have an entry that nobody filed |
| X2, the worker never asks and never stops | A2: the books have DK000000000015 2 times |
| X3, the order to send is stored after the commit | A1: DK000000000011 has 0 send orders |
| X4, a notice that is too early is thrown away | A3: DK000000000005 ended as ACCEPTED |
| X5, a measure without a rule is ignored | The loudspeakers get an amount, and nobody is asked |
