**Background Utilities** adds a witness-based action log, dice, chat and display-name profiles,
shared administrator notes about a player, two chat channels, a client-side library of items that
follows a player between servers, an operator's tools for placing and removing visual effects, and
control over player names — the tags above their heads, and whether a name is listed at all — for
NeoForge 1.21.1.

## Install

1. Minecraft **1.21.1** with **NeoForge 21.1.250** or newer.
2. Put the jar from this release into your `mods/` folder, together with:
   - **ldlib2 2.2.48 or newer** — required, the menus and their widgets
   - **Ember's Text API 3.0.3 or newer** — required, every styled line of chat, log and name
   - **Photon 2.2.11.a or newer** — optional; without it the effect tool configures and previews but
     places nothing
   - **Symbol Chat** — optional; it is a Fabric mod, so it also needs Sinytra Connector and the
     Forgified Fabric API, and it adds the symbol buttons in the item editor and administrator notes
3. On a server, the same jars go in the server's `mods/` folder. The mod keeps its databases in
   `serverconfig/backutils/`, inside the directory the server runs in.

Everything the mod adds is documented in the [README](https://github.com/sergwey/Background-Utilities-1.21.1#readme).

## How this mod was made

**The code is AI-generated** — written with an AI coding agent, directed and reviewed by a human.

**No image in this mod is AI-generated.** Every texture, sprite, icon, model and drawing is the
author's own work.

The client chest is not this mod's idea: it comes from [NBT Editor](https://github.com/mega12345mega/NBT-Editor)
by mega12345mega, and is rewritten here for this mod's conventions and file format.

## Reporting a problem

Issues belong in this repository. Please include the game log from a run that shows the problem, and
say whether it happened in single player or on a server: half of this mod only does anything on a
server.
