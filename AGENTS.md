# Working in this repository

Background Utilities is a NeoForge mod for roleplay servers: a witness-based action log, dice, chat
and display-name profiles, two chat channels, an operator item editor, a banner text that stays beside
the log, and two tools that place and remove visual effects. Minecraft 1.21.1, NeoForge 21.1.250,
Java 21, ldlib2 and Ember's Text API.

This file is for whoever — or whatever — works on it next, and says the things that are not visible
from the code and are expensive to learn by breaking them.

## Build and run

```
./gradlew build        # the whole build
./gradlew test         # the JUnit tests in src/test, on the game's own classpath; build runs them too
./gradlew runClient    # a dev client, game directory run/, with Sable installed so the effect tool's
                       # sub-level support can be exercised
./gradlew runServer    # a dedicated server in run-server/, meant to run beside a client, with the same
                       # Sable: a server without it answers every sub-level placement with nothing
./gradlew runSymbolChat # the client with Sinytra Connector and Symbol Chat, game directory run-symbolchat/
./gradlew runCitResewn # the client with Connector, CIT Resewn, its NeoForge patcher and RP Renames, in
                       # run-citresewn/: the arrangement in which RP Renames' creative tab goes missing
./gradlew runInline    # the client with Inline and Cloth Config, game directory run-inline/: the
                       # arrangement in which [item:diamond] is drawn in line with the text
./gradlew runMouseTweaks # the client with Mouse Tweaks, game directory run-mousetweaks/: the
                       # arrangement in which dragging and shift-clicking are that mod's business
```

`run/`, `run-server/`, `run-symbolchat/`, `run-citresewn/`, `run-inline/` and `run-mousetweaks/` are separate game
directories on purpose; the README explains the test server, including the address to connect to, and
the CIT Resewn, Inline and Mouse Tweaks runs, including what each of them exists to reproduce.

Sable is installed into the two default runs by `installSableMods` and `installSableServerMods`, which
`runClient` and `runServer` depend on, and into no other run: it is what the sub-level support is for,
and the compatibility runs exist to test this mod beside other things rather than beside the one mod
that rewrites block clipping, particles and entity movement. `./gradlew cleanSableMods` removes it
from both, and removes nothing else — those folders also hold this mod's own runtime mods.

## What "it works" has to mean

- **`./gradlew build` passing is not the same as the mod loading, and neither is javac passing.** The
  metadata template, `src/main/templates/META-INF/neoforge.mods.toml`, is expanded by the
  `generateModMetadata` task from the `replaceProperties` map in `build.gradle`. Every `${...}` used
  in that template has to be a key in that map, or the build fails and the only symptom in the game is
  a mod that is not there; write the value into the template when it is a fixed one, as the author
  field does.
- **The mod must load on a dedicated server, not only in a client.** Half of it is server-side — the
  databases, the log, what a tool does for somebody else — and a client-only class reached from
  common code fails on a dedicated server while being perfectly invisible in a client.
- **Say what was observed, not what was intended.** "It compiles" and "it should work" are not
  evidence. If something was not run, say that it was not run.

## Conventions

- British spelling in comments, documentation and language files.
- Comments and javadoc say *why*, not what. Where a decision looks arbitrary, the reason belongs
  beside it.
- Nothing is written to the log to debug with: no debug prints, no per-frame or per-tick lines. What
  the mod does write is a record — one line per channel message, per recorded action, per roll and per
  administrator change, refused ones included — and the channel line carries the real account name
  where the chat itself shows the player's profile, which is what a console is for. Anything else is an
  error, logged only when something is wrong.
- Every language key goes in both `src/main/resources/assets/backutils/lang/en_us.json` and
  `ru_ru.json`.
- Never soften, skip or delete a check to make it pass. Correcting a check that pinned behaviour
  which never actually happened is different, and is how several of them were fixed — say so when
  that is what is happening.
- Item models are 3D and deliberately carry no `parent`: `minecraft:item/handheld` leads to
  `builtin/generated`, whose item model generator throws the elements away.

## Assets, and how this mod was made

- **The code is AI-generated**, written with an AI coding agent under human direction and review.
- **No image is AI-generated.** Every texture, sprite, icon, model and drawing is the author's own
  work. Do not add AI-generated images to `src/main/resources`.
- The statement above is kept in three places, and they must agree: the README's "How this mod was
  made" section, `.github/release-notes.md`, and the `credits` field of the metadata template (the
  one place it is visible inside the game).

## Versions and releases

`mod_version` in `gradle.properties` is the version of the jar and of the release. A release is made
by pushing a tag whose name matches it, and `./gradlew releaseVersion` is the whole of that — it bumps
the patch (`-PnewVersion=0.2.0` for a version chosen by hand), commits it as `Release X`, tags `vX` and
pushes both. It refuses a dirty working tree, because the release commit is meant to be the version
alone, and it builds before it writes anything, so a tag is never placed on a tree that does not
compile. The release workflow verifies the tag against the file and fails if they disagree.

```
# set mod_version=0.2.0, commit, then:
git tag v0.2.0
git push origin v0.2.0
```

`.github/workflows/release.yml` builds the mod with the same build the development workflow runs and
publishes a GitHub release with the jar attached, using the repository's own token — no third-party
action and no contributor is added. The release notes are `.github/release-notes.md`, so what a
release says is reviewable in the repository rather than typed into a form; under them the workflow
prints the commit subjects since the previous tag as "What changed in this version". A Modrinth
version, when one is published, is published as a release and gets the same changelog, so commit
subjects are written to be read as changelog entries.

## Licence

**GPL-3.0-only** — `mod_license` in `gradle.properties`, full text in `LICENSE`. The same licence is
chosen on Modrinth, and the two are kept the same. Photon is GPL-3.0 and this mod calls its API
directly, which is where the obligation comes from. Anything added to the project has to be under a
GPL-3.0-compatible licence, and code must not be copied from a project whose licence is not compatible
with it.

One piece of somebody else's code ships inside the jar — sqlite-jdbc, Apache 2.0, bundled unmodified
by `jarJar`, its licence text inside the nested jar — and a second does since sub-levels: Sable
Companion, MIT, likewise bundled whole with its licence inside it, and likewise named in the README's
licence section. Sable itself is PolyForm Shield and is neither compiled against nor bundled; the
build compiles against the companion, which is MIT and is Sable's own answer to a third-party mod
wanting to support it. The mods tested alongside this one are never redistributed: the runs install
them into game directories that git ignores.

The client chest's *idea* comes from NBT Editor, which the README and the `credits` field name with
links. No code, data or assets are taken from it, so nothing of its licence travels with this jar —
if any ever is, that changes, and the licence section has to be read again before it is committed.

RP Renames is under the Team Durt Licence, which permits use as a library or integration **provided it
is a soft or hard dependency taken from their own sources** — which is what the reflective call in
`RpRenamesTab` is — but forbids publishing, distributing or sublicensing it. So: never copy RP Renames
code, assets or jar into this project or its release, and keep reaching it reflectively. Its own
licence notice belongs with its own files, not here.

## Checks that exist here

**`src/test` holds the JUnit tests**, and `./gradlew test` (which `build` runs as well) is the
command that runs them. They run on the game's own classpath — ModDevGradle's `unitTest` puts
Minecraft there — because some of what they check is written in Minecraft's own classes: the
client chest's page files are NBT. What is covered today:

- `ProfileMarkupTest` — the allow-list over a player's chat format: what is accepted, what is
  refused, the nesting and tag caps, the shape rules an operator's format is held to, profile
  names, and the format the simple controls build.
- `ActionTextTest` — what a typed line counts as: `*action*`, `^silent action^`, or ordinary chat.
- `MarkupWrapTest` — wrapping to a width, the written `\n`, reopened tags, and truncation.
- `ProfilePlaceholdersTest` — the `{player}` placeholders and the underline a viewer's name carries.
- `PageFilesTest` and `PageNamesTest` — the client chest's page files and page names: round trip,
  quarantine of a page that cannot be read, moving an old library in, and the names file.

A test asserts the rule the code documents rather than the code's present shape: when one fails,
read the rule it names before deciding which side is wrong.

The maintainer also keeps a throwaway harness under `build/tmp/` — a compile check, a lint pass, a
metadata check and a set of `main()` suites for the things JUnit is not wired to reach: the profile
storage and the edits made to it, the command readings for rolls and silences, items in chat, the
settings table and the client config, the effect tool's placement and its data, the item editor, the
tool sounds, and the HUD banner's text and placement. It is not committed, because it is regenerated
as the work needs it, so a fresh clone will not have it. If `build/tmp/` is present, run what is
there before claiming a change is done; if it is not, run the tests, build, run the game, and say
what was run.
