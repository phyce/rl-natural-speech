# Features

### Right click option menu
Right click on any player/npc to `configure` their voice, assign a random voice, `mute` them or `listen` exclusively to them.<br/>
![](https://narration.studio/storage/runelite/features/right-click.png)
### Voice Explorer
Choose from over 1000 different voices for your character. 
You can use the Included voice explorer to preview a voice:<br/>
![](https://narration.studio/storage/runelite/features/voice-explorer.png)

### Narrator

Set a `Narrator voice` that will read books, game messages related to your interactions, and examine messages. Without a narrator voice, message boxes are read by your `Personal voice ID`, or `System message voice`.

While the narrator talks, other voices can be made quieter with the `Other voices volume` setting, or go silent with `Mute other voices`.

### Audiobook mode

Most readable items can now be listened to, and will be stored in your library so they can be replayed at any time.

Open a book, letter, note or scroll in the game and press `Play audiobook` to hear it in the narrator voice, or `Play this page` to start from the page you are on. Turn on `Auto read books on open` to start reading as soon as you open one. Your books are stored in your `Library` collection, where you can replay them whenever you want. The buttons can be hidden with `Show audiobook buttons`, and `Save books to Library` can be turned off.

### Vast Customization

Explore the many customization options to fine-tune your TTS experience.

### Speech speed

Customize speech speed using `Piper speed` and `ElevenLabs speed`.

### Party options

You can make your friends messages sound louder by adjusting the `Friends volume boost`, or you can listen to them exclusively by using `Friends only mode`. Set a limit of how many people there is around you before the plugin stops generating audio clips.

### Friends volume boost
You can boost the volume of your friends to make them sound louder than the rest of the players.

### Spam Prevention

Intergrated with [Spam Filter](https://runelite.net/plugin-hub/show/spamfilter) and [Chat Filter](https://github.com/runelite/runelite/wiki/Chat-Filter) so you don't have to listen to spam!<br/>
![](https://mechanic.ink/img/osrs/features/spam-prevention.png)

### Commands

`::setvoice` - Use this command to set the voice of a player.<br>
**Example**: `::setvoice libritts:120 Zezima`

`::unsetvoice` - Use this command to unset a previously configured voice of a player.<br>
**Example**: `::unsetvoice Zezima`

`::checkvoice` - Use this command to check your own currently set voices or the voice of another player.<br>
**Example**: `::checkvoice zezima`

`::nslogger` - Use this to change the logging level. Available options - `ERROR`, `WARN`, `INFO`, `DEBUG`, `TRACE`.<br>
**Example**: `::nslogger TRACE` 




---
# Changelog

## 1.5.0
- Added option to use a narrator
- Added audiobook mode to listen to books
- Added library to allow to re-listen books you have opened
- Added ability to set custom voices for clan chats and friends chats
- Added ability to customize speech speed for Piper and ElevenLabs
- Added ability to toggle sidebar panel button visibility
- Added ability to mute game messages in mastering mixology
- Elevenlabs errors now show in the panel under status
- Increased the cooldown time for in-game duplicate messages
- Fixed issue where the same player might end up having different voices in different chat channels
- Fixed issue with moderator chat not being handled properly
- Below level mute only mutes characters in the world
- Other various improvements, changes, and fixes

## 1.4.0
- Added right-click submenu options to assign random male & female voices
- Added ElevenLabs engine
- Added `Character Voices` tab to view, edit, and remove player & NPC voices
- Right-click `Configure` now has a new voice selection menu
- Added ability to toggle login/logout messages
- Added single message queue option for public chat + max queue size
- Improved message processing
- Other changes and fixes

## 1.3.1
- Disabled overhead TTS in boss areas
- Fixed issue of not being able to set custom NPC voices via right click submenu

## 1.3.0
- Added Czech, Welsh, Finnish and Danish voices
- Added Group Ironman chat support
- NPC and player dialog now share a single audio queue
- Added `Friends only` mode
- Numerical abbreviations (k, m, b, t)
- Added a Discord help link to the main settings panel
- `Mute Grand Exchange` now also mutes NPC overhead text in the GE
- `Global NPC voice` now properly overrides per-NPC voice settings
- Fixed numbers with commas in system messages not being read correctly
- Clan / clan guest system messages now also respect the matching channel toggle
- Renamed the `Dialogs` toggle to `NPC dialogs` and added `Player dialogs` toggle
- Added integration with Twitch plugin
- Added Friend volume boost option
- Added `Use common abbreviations` option
- Added `Use for dialogs` option to enable abbreviations for NPC dialogs
- `Shortened phrases` are now `Abbreviations`
- `Abbreviations` field is now `Custom abbreviations`
- Added ability to skip NPC dialogs
- Added ability to silence duplicate messages
- Other changes and fixes

## 1.2.6
- Updated Menu event handler to work with the latest update affecting submenus

## 1.2.5
- Fixed issue for instances when piper would crash because of incorrect encoding

## 1.2.4
- Fixed issue with shortened phrases using special characters not working

## 1.2.3
- Fixed issue with `mute others` also muted local player, and `mute self` not doing anything

## 1.2.2
 - Fixed issue with setting NPC voices

## 1.2.1
 - Re-added Dutch
 - Fixed issue where option to disable dialogs didn't work
 - Fixed issue where option to disable examine text didn't work for all examine messages

## 1.2.0
 - Added filtering by [Spam Filter](https://runelite.net/plugin-hub/show/spamfilter) and [Chat Filter](https://github.com/runelite/runelite/wiki/Chat-Filter)
 - Muting a player/npc will persist between sessions
 - Right click menu entry UI improvements, including new icons
 - Added ability to enable right-click menu only when holding the shift key
 - Configuring a voice now pre-populates field with current voice
 - `Mute-others` has been renamed to `Listen`
 - NPC Overhead text now also goes through block/allow filters
 - Removed rich text information from messages going into the TTS engine
 - Many performance, stability and codebase improvements

## 1.1.1
 - Removed a few voice packs as they need retraining
 - Added more text abbreviations

## 1.1.0

 - Added more voices: German, French, Dutch, Vietnamese, Italian, Russian
 - Added option to disable overhead text
 - Added ability to set global default voice to all NPCs
 - Added ability to set custom voice for system messages
 - Added master volume setting
 - Added more voice configuration options in the right-click menu
 - Added option to disable TTS in crowded areas
 - Changed Right-click 'TTS' menu name to 'Voice'
 - Renamed Voice Repository -> Voice Packs
 - Renamed model:id -> voice:id inside in-game voice config window
 - Fixed Engine status now shows the right information when piper is not found
 - Fixed Voice Repository now disables download when engine path is invalid
 - Fixed Text to speech engine now stops after user changes engine path 
 - Fixed MacOS now un-quarantines piper after initial attempt failed due to incorrect piper path
 - Fixed Voice Explorer search by gender
 - Fixed TTS issues with dialog text decoration
 - Fixed Piper clears task and audio queue when stopped
 - Fixed Personal voice ID not working under various circumstances
