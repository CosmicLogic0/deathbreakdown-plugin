![Death Breakdown Plugin](https://raw.githubusercontent.com/CosmicLogic0/deathbreakdown-plugin/main/docs/images/header-plugin.png)

**See exactly what killed you, on a vanilla client.**

**Forge · NeoForge · Fabric · Paper plugin**

> ⚠️ **Requires [LogicLib Plugin](https://www.curseforge.com/minecraft/bukkit-plugins/logiclib-plugin) 0.3.0 or newer.** Put it in your `plugins` folder too.

Your players die and all they get is "slain by Skeleton". This is the **server plugin version** of [Death Breakdown](https://www.curseforge.com/minecraft/mc-mods/death-breakdown): every death comes with a recap of the last 10 seconds, and **nobody has to install a mod**.

---

🧩 **Works on vanilla clients. Nothing to install on the player's side.**

## ▶️ How to use
1. Put **Death Breakdown Plugin** and **LogicLib Plugin** (0.3.0 or newer) in your `plugins` folder and restart. No setup needed.
2. When a player dies, a one-line recap appears in their chat. They **hover [details]** for every hit, or **click [Open recap]** for the book.
3. `/db help` lists everything; `/db history` shows their last few deaths.

## 🔥 What it does

### 💬 A recap in chat
Right after dying, players get a one-line summary: who killed them, how much damage they took and what their armor and enchantments stopped. **Hover** any hit for the details.

### 📖 Or as a book
Click **[Open recap]** and the full recap opens as a book: one page per hit, final blow last. Nothing is added to the inventory. (On 1.12.2, which can't open books, the pages show in chat.)

### 🛡️ Armor and enchantments, separately
Every hit shows how much **armor** stopped and how much **enchantments** stopped, plus Resistance, absorption hearts and shields.

### 🔁 See it again
`/deathbreakdown` (or `/db`) reopens your last recap anytime.

### 📜 Your last few deaths *(new in 1.1.0)*
Each player's **last 5 deaths** are kept, even after they leave or the server restarts (`plugins/DeathBreakdown/history`). `/db history` lists them; click one to open it. Filter them by what killed you: `/db history creeper`. `/db find diamond` finds the death where someone lost their diamonds, or a killer or weapon. `/db pin` keeps a death when newer ones push the others out (up to 10 each), and `/db pins` lists them. You can keep up to 50 per player (`history-size`).

### 🎒 What you had on *(new in 1.3.0)*
The armor they wore and what they held, with enchantments and durability, in the hover, the book and the copied text.

### 📊 Your death stats *(new in 1.4.0)*
*"Death number 12, 3 since you joined. Zombie killed you 5 times."* `/db stats` shows a player's totals and top 5 killers.

### 🎒 What you lost *(new in 1.7.0)*
`/db items` lists everything you dropped, with counts and enchantments, and even what was inside your shulker boxes. A countdown shows about how long your items stay on the ground, and you get a warning above the hotbar when a minute is left. It also tells you which level you lost.

### 📣 Showing a death to others
`/db share` shows a player's death to everyone: one line in chat, and a click opens the whole recap. `/db share Steve` shows it only to Steve. It never says where they died, and what they dropped is left out, so nobody runs for the loot. You can turn it off or change the wait between two shares in config.yml, and `deathbreakdown.share` says who may do it.

### 📊 Statistics
`/db stats` says how long a player has been alive, their longest life, how often they die on average, the biggest hit they ever took and the most items they lost at once. `/db stats killers`, `/db stats kinds` and `/db stats days` draw charts right in chat.

### 😮‍💨 While they're still alive
`/db now` looks at a player's last seconds before it's too late: what hit them and how often, what their gear stopped, and *"At this pace you have about 6 seconds left."* After a fight that left them with almost no health, one line tells them what nearly got them: *"Close call! 1.5❤ left after Creeper."* Hovering it shows the whole fight, and so does `/db close`. `/db stats` counts close calls. Players can turn the message off for themselves, and you can for everyone (`close-calls` in config.yml).

### 💓 How your health went down
`/db health` shows your last seconds as a graph in chat, one row a second: how much health you had, every hit, and what you healed in between. The details and the book say it in one line, like "From 10❤ to 0 in 4.2 seconds. You got 3❤ back on the way.", or that you were too hungry to heal.

### 🧪 Your potion effects
The details and the book show every effect the player had when they died, with its level and the time left, and the ones that ran out in the last seconds. There's a tip like *"Your Fire Resistance ran out 2.4s before you died."* or *"You had a Totem of Undying, but not in your hand."* `/db effects` lists them with what each one does.

### 💡 What would have helped *(new in 1.6.0)*
In the hover and the book. It works out which protection would have made the biggest difference: *"Fire Protection IV would have stopped 4.8❤ more."* If nothing would have, you get one line that sums it up instead: *"Lava did 80% of the damage."*

### 📋 Copy it *(new in 1.1.0)*
Click **[copy]** (or `/db copy`) to put the recap on your clipboard as text, for Discord or a bug report. Copy links need Minecraft 1.15+; on older servers `/db copy` prints the text instead.

### 👮 For staff *(new in 1.1.0)*
`/db player <name>` shows another player's last recap (permission `deathbreakdown.others`, ops by default).

### 🎨 Every player makes it theirs *(new in 1.2.0)*
`/db settings` opens a clickable menu in chat with pages for **General**, **Colors**, **Death marker**, **Action bar** and **Sound**, plus **[Preview]** and **[Reset to defaults]**. Each player's choices are saved just for them.
- **Colors:** presets (default, **colorblind**, high contrast, soft, mono) or a hex code like `#FF8800` for each color (servers before 1.16 use the closest chat color).
- **Death marker:** particles or a beam at the spot where they died, seen only by them. Particle type, size, spacing, how long and how far.
- **Action bar:** what killed them, how far the spot is and which way, and how long ago.
- **Sound** when the recap book opens, with a volume.

Everything new is **off by default**, and the default look is the same as before.

### 🛠️ You set the limits *(new in 1.2.0)*
In `config.yml`, `player-defaults` sets what players start with and `player-settings` sets what they may pick: turn the marker, the beam, the action bar or sounds off, or cap the marker time, range, update speed and particle size. Set `enabled: false` and everyone uses your defaults.

### 💾 It remembers
Settings live in `plugins/DeathBreakdown/config.yml`: the time window, hearts or health points, chat on death, opening the book on respawn, which columns show, the tip line and how many deaths to keep. `/db reload` applies changes and tells you about any value it couldn't read. If config.yml has a typo that breaks the file, it's kept as `config.yml.broken-<date>` (never thrown away) and the plugin runs on the defaults.

| Command | What it does |
|---|---|
| `/db` | Your last recap as a book (in chat on 1.12-1.13) |
| `/db chat` | The chat summary again, with [details] |
| `/db history` | Your last deaths, click one to open it |
| `/db show <number>` | Open one from the history (1 = newest) |
| `/db history <cause>` | Only deaths by that cause, like `creeper`, `lava` or `players` |
| `/db find <words>` | Deaths by killer, weapon or something you dropped, like `diamond` |
| `/db pin`, `/db unpin`, `/db pins` | Keep a death when newer ones push the others out, stop keeping it, list the kept ones |
| `/db items` | Everything you dropped (add a number for an older death) |
| `/db health` | How your health went up and down before you died |
| `/db effects` | The potion effects you had, and the ones that had just run out |
| `/db now` | While you're alive: what just hit you and how long you'd last |
| `/db close` | Your last close call again |
| `/db share` | Show your last death to everyone (add a player's name, or a number for an older death) |
| `/db shared` | The deaths others shared, click one to open it |
| `/db stats` | Your total deaths, top killers, records and close calls |
| `/db stats killers`, `kinds` or `days` | A chart of what killed you, which kinds of death, or the last 14 days |
| `/db copy` | Copy your last recap as text |
| `/db settings` | Your own colors, death marker, action bar and sound (`deathbreakdown.settings`, everyone) |
| `/db help` | All of this, in game |
| `/db player <name>` | Another player's last recap (`deathbreakdown.others`) |
| `/db reload` | Reload config.yml (`deathbreakdown.reload`) |

## 🆚 Plugin vs mod
The plugin gives the same recap in **chat and a book**. The mod adds the **recap screen** and the **K key**, but players have to install it.

## 📦 Requirements
- **Paper** (or a Paper fork): Minecraft 1.12.2, 1.16.5, 1.18.2, 1.19.2, 1.20.1, 1.21.1, 1.21.11, 26.1, 26.2, 26.3, 26.4 and 26.4.1. One jar for all of them.
- **Requires [LogicLib Plugin](https://www.curseforge.com/minecraft/bukkit-plugins/logiclib-plugin) 0.3.0 or newer** (shared code for my plugins). Without it, or with an older one, the plugin doesn't start and the console says what to get.
- Server only. Players don't need anything.

Source and bug reports: https://github.com/CosmicLogic0/deathbreakdown-plugin

---

## ❤️ Support the plugin
![Help keep this mod alive](https://raw.githubusercontent.com/CosmicLogic0/deathbreakdown-plugin/main/docs/images/donate.png)

Death Breakdown is free. Donations keep it up to date with fixes, new Minecraft versions and new features. [Donate with PayPal](https://www.paypal.com/paypalme/DylanEMason) - any amount helps. Thank you!

---

🎮 Want to see it in action? Come play on **Logic Survival** (`play.logicsurvival.fyi`), the survival server run by the maker of this plugin.
