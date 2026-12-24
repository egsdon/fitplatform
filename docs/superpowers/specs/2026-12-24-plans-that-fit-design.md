# Plans that fit the runner

Running and plans are the heart of the app. Today a plan without a race is the same for everyone who runs as much, and once it starts it never looks at what was really run. This changes both: a walk-through asks what someone wants, every answer changes the plan, and the plan keeps fitting itself to what happens.

## Goals

- A plan for a purpose: raise VO2max, run faster, run longer, stay fit, come back after a break, all-round fitness, a race, a first 5 km.
- A walk-through before the plan: one question a page, with what the app already measured filled in.
- Every question changes the plan. A question that changes nothing isn't asked.
- The plan can be changed while it runs, by the runner or by a suggestion, always with their yes.
- The same answers always give the same plan. No AI, no predicted race times, no made-up numbers.
- Older apps keep working: a request without the new answers gives exactly the plan it gives now.

Not now: age (the evidence is thin), triathlon and gym races, plans of two runs a week, a race that is hilly.

## What the research says, and the rule it became

| Finding | Rule |
|---|---|
| VO2max rises most with hard pieces of 2 minutes or more and about 15 hard minutes a session; the gain levels off at 20 to 30 minutes ([meta-analysis](https://link.springer.com/article/10.1186/s13102-026-01766-x), [dose study](https://link.springer.com/article/10.1007/s40279-026-02528-y), [network meta-analysis](https://pmc.ncbi.nlm.nih.gov/articles/PMC12218014/)) | VO2max plans have 2 to 4 minute repeats every week of their build, 12 to 24 hard minutes in all; usually 8 weeks |
| For recreational runners a pyramid (much easy, some tempo, a little very fast) works at least as well as polarized training ([review](https://doi.org/10.1007/s40279-024-02149-3), [92 marathon plans](https://pmc.ncbi.nlm.nih.gov/articles/PMC11065819/)) | At least about four fifths stay easy in every plan; the second hard session is tempo |
| Fitness holds for up to 15 weeks on far less running as long as the intensity stays ([review](https://pubmed.ncbi.nlm.nih.gov/33629972)) | Staying fit: the same time every week, one fast run a week |
| Training changed by how runners recover and run beat a fixed program: 10 km 6.2 % faster against 2.9 % ([trial](https://pmc.ncbi.nlm.nih.gov/articles/PMC9473708/)) | "How did it feel?" after a run, and suggestions from the answers |
| A single run more than a tenth longer than the longest of 30 days goes with more injuries; so does more than 30 % more running within two weeks ([novices](https://doi.org/10.2519/jospt.2014.5164)) | The engine's limits stay for everyone: long runs at most a tenth longer, weeks at most a tenth more |
| VO2max falls about 4 % in two weeks off and over 10 % after more than four ([runners](https://pubmed.ncbi.nlm.nih.gov/1487339/), [table](https://pmc.ncbi.nlm.nih.gov/articles/PMC10853933/table/T1)); one athlete came back from half his usual running to all of it in 6 weeks | Coming back starts at a part of the usual week, the smaller the longer the break, with easy weeks first |
| Three in ten beginners stop within half a year, half of them injured ([Start to Run](https://pubmed.ncbi.nlm.nih.gov/29934211/)) | Something that hurts makes the whole plan careful |
| Runna asks for ability, weekly running, days, goal, difficulty and how fast to grow, and rebuilds after missed weeks ([how it builds](https://support.runna.com/en/articles/15231838-how-does-runna-build-your-training-plan-around-your-current-fitness), [preferences](https://support.runna.com/en/articles/10393191-how-to-use-training-preferences), [realignment](https://support.runna.com/en/articles/10026375-how-to-use-the-plan-realignment-feature)) | One question for difficulty and growth together; ability is measured, not asked |

Books (Daniels, Pfitzinger, Hansons, Hudson) agree on most running easy, one or two hard runs a week, and going from general to like the race. The shares a comeback starts at are a careful choice of ours: no trial compares them.

## The questions

1. **What do you want?** A race (5K, 10K, half, marathon), or: raise my VO2max, run faster, run longer, all-round fitness, stay as fit as I am, start again after a break, my first 5 km.
2. **How do you run now?** Time a week and longest run, measured from the runs of the last four weeks and shown as numbers, to change. Coming back: how long the break was and how much was run before it. Does anything hurt, or did it lately?
3. **When?** Race day and target, or weeks (each purpose starts at its usual number), and the first day.
4. **Your week.** Runs, rest days, long-run day (filled in from the days they really run), and the most time for the other runs: 45 min, 1 h, 1 h 30 or no limit.
5. **How hard?** Easy on me, balanced, push me. For a race or all-round fitness also what is harder: speed, distance, neither.
6. **What can you use?** Hills nearby, strength days.
7. **Your paces**, as now.
8. **Your plan so far**: every answer in a row that leads back to its question, then the button.

A first 5 km keeps its three questions. The hill at the top changes with the purpose: sharp climbs for VO2max, a steep one for speed, a long rise for distance, a level ridge for staying fit, a dip and a way up for coming back.

The draft then says why it looks as it does, in a few short lines read off the plan itself.

## What each answer does

**Purpose** (`PlanFocus`, sent with the goal `GENERAL_FITNESS`, so older apps read such a plan as general fitness):

| | Weeks | Volume | Harder runs |
|---|---|---|---|
| VO2MAX | 8 | grows at half speed once the build starts | base (a third): tempo and hills in turn; build: intervals of 12 to 24 min every week, tempo second |
| SPEED | 8 | the same | base (a third): hills and short fast repeats; build: short repeats and intervals in turn, tempo second |
| ENDURANCE | 12 | up to 7 h, long run up to 2 h 30 and 45 % of the week | tempo and hills, then tempo |
| FITNESS | 12 | as now | as now |
| MAINTAIN | 8 | stays | tempo and intervals in turn |
| COMEBACK | 8, 10 or 12 | from 60, 50 or 35 % of the usual week (2 to 4 weeks, 1 to 2 months, longer away) up to it, never beyond | none for 2, 3 or 4 weeks, then one a week; after a long break the first two weeks run and walk |

**Effort:** easy on me: weeks grow 5 %, one harder run at most. Balanced: 8 %, as now. Push me: 10 %, a second harder run from 4 runs a week in the build. Never more than two.

**What is harder:** speed puts intervals first in the build and fast repeats into the base. Distance puts tempo first and gives the long run 5 points more of the week.

**Something hurts:** 5 % growth, three weeks without a harder run, one a week after that, no hills, sprints or strides. The page says to see a doctor or physio if running hurts.

**No hills:** short fast repeats on the flat in their place. **Most time:** no run but the long one is longer; a harder run gets less work, never a shorter warm-up.

## While the plan runs

- **Change my plan:** the week, effort, hills, something hurts, most time and paces can be changed any day. From the next Monday on the plan is built anew by the same engine: same phases, same last day, starting from what was run lately (the bigger of the last two weeks, or the 28-day average if that is more). Done runs and own workouts stay.
- **How did it feel?** Easy, right or too hard, one tap on a run that is done.
- **Suggestions**, beside the ones there are (rough night, missed run, paces):
  - less than 65 % of two whole weeks was run: fit the rest to what you run;
  - two of the last three harder or long runs felt too hard: one step easier (already the easiest: a tenth less);
  - the last three all felt easy and none was missed: one step harder, never when something hurts.
  - A no is remembered for two weeks. Never during days off.

Older apps don't know these suggestions and don't get them: the app asks for them with `reshape=true`.

## Approaches weighed

1. **One engine with a shape per runner** (chosen): the limits that keep a plan safe stay in one place and are tested on hundreds of random runners.
2. A template per purpose, like the books: easy to read, but fixed weeks don't fit anyone's days or volume.
3. A language model writes the plan: can't be checked, and the same answers would give different plans.
