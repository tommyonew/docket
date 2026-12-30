# Three choices and what they cost

## 1. Ask before sending again

**The problem.** The service sends a declaration, and no answer comes. Maybe the office never got it, or maybe only the answer was lost. Sending again can file it twice. Not sending again can forget it.

**The choice.** A declaration has one reference number, the LRN, made from its own id. The order to send it is stored in the same transaction as the filing. After an unclear answer the service asks the office for this LRN, and it sends again only when the office has never heard of it. A day after the first try it does not send at all any more, because the office remembers an LRN for only 48 hours. Then a person decides.

**What it costs.** The office must be able to answer the question, and not every authority has such a request. When the office is away for a whole day, a person gets every order that was tried in that time, although none of them has left. And one gap stays: a computer that sleeps for days between reading the clock and sending.

**What else was possible.** Sending again and trusting the office to refuse the copy is less code. It works only for 48 hours, and `make sabotage` shows what happens after that.

## 2. A type for each state

**The problem.** A declaration that is accepted twice, or changed after it was filed, is a legal problem. With one class and a status field, each function must remember to check the status.

**The choice.** Each of the seven states is a Kotlin type of its own and has only its own moves. A draft has no function to file it, so such code does not compile. When a state is added, the compiler lists every place that must decide something about it.

**What it costs.** The database knows no such types. So there is a second form of a declaration, one flat row, and code that turns one into the other and refuses a row that does not fit. The tables repeat the same rules, because somebody can also change a row by hand. A test must run the compiler to show that wrong code does not compile.

## 3. No guessing

**The problem.** The tariff has many kinds of measures, and this project has rules for only a few of them. Leaving out an unknown one gives an amount that looks right.

**The choice.** A measure without a rule is a type of its own, and it always leads to a person. A missing document, a duty by weight or two possible VAT rates do the same. The answer names each reason.

**What it costs.** Many goods get no amount. Of the six saved codes only three do. The loudspeakers have a duty of 0%, but the tariff also asks for a number of pieces, and this project has no rule for that. So a person must look at them, although the amount would most likely be right.
