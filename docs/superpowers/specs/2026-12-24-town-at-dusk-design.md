# Town at dusk: the new design

24 Dec 2026. Approved. Built, all eight steps. Left: the run on an iPhone's lock screen.
Changed since: the app opens on Plan, and the tabs are Plan, Feed, Town and You.

![The eight main pages](2026-12-24-town-at-dusk.png)

The town, the people and the numbers in the picture are made up. The name on the first page is a placeholder.

## Why

Holding the real streets of your own town is what sets this app apart, and today it is two taps deep. Competition is
spread over many pages, and Progress collects whatever had no other place.

This design puts the town on the first page and makes every page one idea from the same world: streets, signs, lamps
and houses under the evening sky.

**It works when:**

- Opening the app shows your streets, and which ones you are about to lose.
- Today's run and the streets to save are one button.
- Each page can be told apart by its shape alone.
- Nobody has to learn a rule to read a page.

**It fails when:**

- A picture hides a number someone needs.
- The first page is slower than today's.
- The town pushes someone to run on a rest day.

## Not part of this

- The rules for points, ranks and territory stay as they are.
- Features cut since: bets, the treasure run, birthdays, "Then and now", the easy-day card, and the bars for the best hour. Every
  other page keeps a place (see "Where every page goes").
- The app's name.
- A light theme.

## Approaches

**The look.** Three were drawn.

| | For | Against |
|---|---|---|
| **Town at dusk (picked)** | What makes the app different comes first | The most work: a tilted map |
| The climb | Close to today's Home, the least work | Streets fade into the background |
| The wall of signs | Bold and quick to read | No map |

**How the town is drawn.** The first way. It was tried on a phone, see below.

| | For | Against |
|---|---|---|
| **Tilt the map the app already has (picked)** | Real streets and real buildings, and it can be moved and tapped | Buildings need a connection the first time |
| Draw it from the streets saved on the phone | Works offline, the exact look, light on the battery | No buildings, and moving around has to be built |

MapLibre Compose 0.21 can tilt the map (60 degrees by default) and raise buildings. It can't draw a sky on phones, so
the app's own sky goes above it, with hills where they meet.

### Tried on a phone, 24 Dec 2026

![The tilted town on a Galaxy A12s](2026-12-24-town-on-a-phone.png)

*Real streets and buildings of Belgrade, pretend runners. Map data from OpenStreetMap.*

A Galaxy A12s (Android 13, 4 GB, battery saver on), the whole screen as a map, with the streets of four pretend
runners. Limits were set before measuring.

| | Limit | Today's flat map | The town |
|---|---|---|---|
| Moving: frames a second | At least 30 | 59 | 58 |
| Moving: 95 of 100 frames come within | 50 ms | 19 ms | 26 ms |
| The same after 3 minutes of moving | The same | Not measured | 59, and 30 ms |
| Standing still: frames drawn in 5 seconds | At most 2 | 0 | 0 |
| Everything on the map, its tiles already on the phone | 2 seconds | 0.9 to 1.4 s | 1.1 to 1.8 s |
| Memory of the trial app | None set | 69 MB | 127 MB |

The phone's own record of the frames it showed says the same as the app's count.

**What it taught:**

- Pitch 60, zoom 15.6, turned by 20 degrees. Buildings at half their height: at full height they hide the streets.
- The streets nobody holds come from the map's own data, not from the server's answer. It looks the same, and the town is
  complete a second sooner. The answer is read beside the map, never before it.
- A sign hangs where its street is nearest to the runner's usual start, and the town is turned and zoomed so that the
  soonest one is in view. In the trial only one of three was.
- Without a connection the streets, signs and sky still show, on dark ground. So the app needn't draw the town itself.

**A loop past loose streets** works with today's search and other weights: 36 loops of 5, 8 and 12 km for pretend runners
in the same city all had the right length, and each saved one to twelve streets. A loop through new streets saved almost
none. It took 0.2 to 0.9 seconds on a computer; the server still has to be measured. Two things follow:

- The signs and the loop are chosen together. Chosen apart, the loop passed by all three signs in one case of four.
- The sheet names the streets the loop saves, and only those. Loops leave out dead ends, so a loose one may not be on it.

### The runner, and the town through their eyes, 24 Dec 2026

![Through a runner's eyes, and the runner from above](2026-12-24-running-through-the-town.png)

*Real streets and buildings of Belgrade, pretend runners. Map data from OpenStreetMap.*

Two ideas of the user's, tried on the same phone. Both work, and both belong to **watching a run again**, alone or beside a
friend who ran the same way. Never while recording: there the eyes belong on the road.

| | Frames a second | 95 of 100 within | Memory |
|---|---|---|---|
| From above: a runner in 3D, the streets light up behind them | 47 to 53 | 35 to 43 ms | 156 MB |
| The same, without redoing the lit line all the time | 55 to 58 | 33 to 34 ms | Not measured |
| Through their eyes, a friend ahead | 56 to 59 | 24 to 33 ms | 285 MB |

- The runner is drawn by the app out of a few round limbs: no 3D model, no game engine, nothing to download.
- Through their eyes is the same map with its camera 1.7 m over the street. Lamps go on as you come, houses have lit
  windows, and the sky is a ring of walls far away, because the map has none on phones.
- With less movement on, or while nothing plays, they stand still and nothing is drawn.
- **Through their eyes is in the app, switched off** (`shared/eyes`, 24 Dec 2026): Settings, seven taps on the version, First
  person. An eye then stands on a run's map and on the replay beside a friend. It plays twice as fast as it was run, and both
  stand on your own way, each as far as they had come. On the same phone: 49 to 54 frames a second, 290 MB.
- **Before everyone gets it:** try an iPhone, bring the memory down, and see how it looks in a village, where the map knows
  few houses and not how high they are.
- **Before the runner from above is built:** light the line behind them without redoing all of it.

**Not tried:** an iPhone, battery use, a slow connection, and real runners' streets.

## Rules for every page

1. **The plan decides how far. The town only decides where.** On a rest day the town offers no run and sends no street
   reminder.
2. **One idea a page.** Everything else on it stays plain.
3. **Every picture is also words.** The number stands beside it, and a screen reader gets one sentence.
4. **Only what the app knows.** No made-up buildings, streets or numbers.
5. **The sky is the real one**, by hour and weather, as now. The ground stays dark at noon too.

## The pieces

**Colours.** Those of today, and two lighter ones so that dark text reads on them.

| Use | Colour |
|---|---|
| You, and the one main button | `#FF8A4F` |
| Text on orange; the ground | `#14121F` |
| Sheets | `#211D30` |
| Text; quiet text | `#FBF3EC`; `#B0A9C2` |
| Lit windows and lamps | `#FFD9A8` |
| Others in town | `#5EA1E9`, `#F28BB0`, `#F5E07A` |
| Streets nobody holds | `#4B4362` |

Text has a contrast of at least 6.7 to 1 on all of these. Others in town are always named too, never told apart by
colour alone.

**Type.** Outfit stays for words. Barlow Semi Condensed (600 and 700, free to use) is new, for signs and large numbers:
it looks like a street sign and fits long names.

**The sign.** A plate with a thin inner line and two screws, in its holder's colour. Long names go over two lines, then
end in "…".

| State | Sign |
|---|---|
| Yours and safe | Straight. Shown when its street is tapped |
| About to be lost | Hangs by one screw, with why: "Goes tonight", "2 days left", "Arta is one run away" |
| Someone else's | Straight, in their colour, with their name |
| Nobody's | Blank, with a dashed edge |

"About to be lost" is what the server calls at risk today: under 3 days left, or someone one run away.

**The lamp** is a day. **The window** is a kilometre, or a mile. **The stone** is a distance: kilometres on a run, and
records.

**Movement.** Each one says something, and all stop when the phone is set to less movement.

| What | Meaning |
|---|---|
| A new sign swings in once | You took a street |
| The far lamp blinks | It goes out tonight |
| The road moves | You are recording; it stops when you pause |
| Lamps go on one by one | The app is working on it |

## The pages

### Town (the first page)

- The town from above, tilted, under the sky. Streets in their holder's colour, others' names over their part of town.
- "You hold 23 streets", and one line on what is at risk.
- At most three loose signs, the soonest first. Tap a sign or a street to open its page.
- **Tap or drag the map** to get it full screen, flat and with street names: what
  Territory and Your town show today, with who holds the most, your next moves and segments.
- **The map's credit** is as small as OpenStreetMap allows: one line, gone after five seconds or at the first touch. The
  round "i" goes too. After that it is found in Settings, with the other licences.
- **The sheet** has today's run and "Run this loop": a loop as long as today's workout that goes along the loose
  streets, with the names of those it saves. "Just run" is always beside it.

| When | What the sheet shows |
|---|---|
| A workout with steps | The workout and "Start", without a loop |
| Rest day | "Rest day", and only "Just run", drawn quietly |
| No plan | A loop as long as your usual run (the middle one of the last ten) |
| Nothing is loose | A loop through streets you haven't run |
| No loop fits | "Start" |
| Already ran today | What the run brought |
| A watch is connected | Its button to send the workout, as now |

| When | What the town shows |
|---|---|
| No run yet | A dark town drawn as a picture, and "Run outside once to see its streets." |
| Streets being looked up | Lamps going on, "Getting your streets" |
| Not playing against others | Only your streets, and an offer to play |
| No connection | The last town the phone has |

### A street

- The street at night with a lamp for each of the last 30 days. Lit ones are days you ran it.
- The lamp that goes out next is marked, with when.
- Its sign, "You ran 4 days", and what the other one needs: "Arta needs 1 run".
- Someone else's days are never shown, only how many runs decide it.
- The button starts the way there, as "Take it" and "Defend it" do now.

### Running

- Distance first and largest, then pace, time and heart rate with a strap.
- A road under the real sky. A stone comes up for each kilometre.
- A sign shows the next turn with a route, or the step of a guided workout.
- Racing yourself or a friend: they are a light on the road, ahead or behind, with the gap in words.
- Pause is the largest button. The map button swaps the road for today's map.
- Voice, lock, safety link and everything else on today's page stay.

### After the run

- The numbers show at once. The signs come when the server has them.
- A street taken: its new sign swings in and the old one drops. More than one: the largest, then a list.
- No street changed: the run on the town, without a ceremony.
- Below it: share, add a title or photos, and the full run page as it is today.

### Plan

- The week is a street of seven houses. A house has a window for each kilometre, lit once it is run. Today's is orange.
- Rest days are trees. A missed workout stays dark, without a word about it.
- A workout without a distance has a clock and its minutes in place of windows. Gym and other sports are low houses with
  their icon.
- Without a plan, only the runs you did make houses.
- Over 20 km a house has three windows in a row, so that a marathon fits.
- "Up the road": the coming weeks as small streets, with the race as a flag.
- The month and the plan's own page are one tap away and keep their lists.

### People

- One building, a floor for each friend, most points on top. The roof is your next rank.
- Seven windows a floor: the days they ran this week. Friends who don't share runs have curtains.
- Up to five floors around you. Tap for all of them.
- Empty floors say "To let" and open the invite.
- On the street below: friends out running now, and "Shout" to cheer.
- The house opens from the Feed tab, and the crew is one tap away. The rival, relays and battles stay where they are:
  on People and on the crew's page.

### You

- Every run of the year is a star: across is the date, and the further it was, the higher and larger.
- Tap a star to open its run. Swipe for another year.
- The months are houses under it. The chosen one says its name and distance.
- Records are a road sign.
- Below: Body, Trophies, Shoes, and all your runs. Settings are at the top.
- **Body** is a new page with the charts of today's Progress: weeks, load, recovery, easy pace, fitness age and what
  Apple Health or Health Connect gives.

### First open

- A dark town with one lamp: "Your town is dark. Run to light it."
- Then today's sign-up, in the new look.

### Small moments

- **Widget:** today's run, and a crooked sign when a street is about to go.
- **Notifications:** a street, and what to do about it. The switches in Settings stay.
- **Lock screen on a run:** distance, pace, how far round and the next turn.
- **App icon:** an orange sign with a road.

## Where every page goes

Four tabs in place of five: **Town, Plan, Feed, You.** Between them, on every tab, a road sign starts a run. While you record, every
page has a strip that leads back to it.

| Tab | Pages of today |
|---|---|
| Town | Home, Territory, Your town, Find a route, Record |
| Plan | Calendar, Workout, its editor, New workout, Plan, All plans, Plan history, New plan, Race |
| Feed | Friends' runs, People (the house), Crew, Find people, Person, Followers, Leaderboard, Rank, Season |
| You | Progress, Year, Last week, Journey, Trophies, Gym, Add a run, Profile, Account, Privacy, Blocked, Plus, Watch, Settings, Legal, Credits |
| Any | A run's page |

What Home shows today moves too:

| Home today | New place |
|---|---|
| The climb with friends | People |
| Best time to run | One line in the Town sheet |
| News, one at a time | One line in the Town sheet |
| Sleep, HRV and other insights | You, Body |
| Race countdown, this week, plan advice | Plan |
| Your picture | Top of You |

## What the server has to add

Built on 24 Dec 2026: [the plan, with what was measured](../plans/2026-12-24-town-at-dusk-3-server.md). Not live yet.

| What | Why |
|---|---|
| Loops that prefer loose streets | It has loops through new streets today; this is the same search with other weights |
| Street names for the turns of a route | Turns are only left and right today |
| One street: its line, the days you ran it, who holds it, how many runs decide it | The lamps |
| The streets a run took and saved | It tells areas today, not streets |
| The days each friend ran this week | The windows. It sends only the latest 20 runs of all friends together |

**First of all, a faster streets answer.** Every opening of the app will ask for it. From reading the code it goes
through every player on the server, not only those in the town. It was measured and fixed: with 150 players in another
town the first answer of a day took 39 seconds, now a quarter of one.

What others may see does not change. Streets near where a run starts or ends stay hidden from them, and A street gives
nobody else's days.

## Speed

- Town shows the last saved town at once and refreshes behind it.
- Starting is no slower than today's 1.35 seconds, measured the same way.
- The map keeps up when moved on a cheap Android phone. If not, the drawn town takes its place.
- The town stands still when nobody touches it, and the road only moves while the screen is on.

## For everyone

- English, Albanian and German, with room for long names.
- Text at twice the size: the sheet scrolls and the picture gets smaller.
- Buttons are at least 48 dp.
- Wide screens: the sheet stands beside the town.

## In which order

Each step can go out by itself.

1. **Try two things on a real phone** (done): the tilted map, and a loop past loose streets.
2. **The pieces** (done): sign, lamp, window, stone, colours and type.
3. **The faster streets answer** (done), and what the server has to add.
4. **Town, A street and the four tabs** (done). Old pages keep their look in their new places.
5. **Running and After the run.**
6. **Plan.**
7. **People.**
8. **You, First open and the small moments.**

## Left to the builder

- The colour of the buildings: a little lighter than the ground, darker than any street.
- The skyline: one drawn shape for all towns, clearly a drawing.
- The final words in three languages, by the rules in `CLAUDE.md`.
