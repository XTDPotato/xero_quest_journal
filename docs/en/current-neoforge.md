# NeoForge Update Guide

[简体中文](../current-neoforge.md) | **English** · [Documentation](README.md) · [New 1080p gallery](../current-gallery.md)

This guide covers `0.3.0` for Minecraft 1.21.1 NeoForge on Java 21. Back up `config/xero_quest/` and the world save. Install both the core and libraries JAR in `mods` on the server and each client.

For 0.3.0, install both `xero_quest_journal-0.3.0.jar` and `xero_quest_journal_libraries-0.3.0.jar` in `mods`. Use the same pair on clients and servers. The library JAR provides quest scripting and rich-text parsing. See [Media and FFmpeg](media.md) for video and extended audio setup.

## Player Shortcuts

| Goal | Where to go |
| --- | --- |
| Read quests and claim rewards | `J` → journal or overview → quest details |
| Track a quest | Select it and press `F`, or use Track below the details |
| Follow a series | Turn on Focus in the lower-right corner and confirm. Eligible quests in the group or linked follow-ups can be tracked as you progress |
| Browse Journey, Legendary Quests or Anecdotes | Use the categories in the overview |
| Read Guide Notes | Use the top-right overview button or click a new note notice |
| Read mail and claim attachments | Press `F8` |
| Open journal chat | Press `Enter`, or change the binding in settings |
| Configure themes, sounds and the HUD | Run `/xero_quest open settings` |

Completed quests with pending rewards remain in progress until claimed. Completion notices temporarily take the bottom tracking slot. Tracking returns when the notice finishes. Swipe or scroll horizontally through anecdote rewards. Hover highlights a reward. A full click or keyboard confirmation opens it, and clicking outside closes the overlay.

## Mod Distribution

The host or dedicated server administrator can open **Distribute Mods** above Settings in the main menu. Choose or drop a NeoForge Mod JAR, review its ID and version, and select **Offer to All Players**. Publish one file at a time, up to 64 MiB. **Update installed Mod by ID** replaces the matching client JAR and backs it up in `xero_quest_mod_backups` in the game instance.

Players can open the download manager in the upper-right corner of a screen such as the inventory. They can accept, pause, resume, cancel, or hide the panel and continue in the background. The same panel can switch between Mod and FFmpeg downloads. The Everyone channel shows each player's live progress and records completion, cancellation, or failure. Restart Minecraft after a successful install to load the JAR from the instance's `mods` folder. If the existing JAR cannot be replaced while Minecraft is running, the verified download stays in `xero_quest_mod_downloads` for manual replacement after closing the game.

## Chat

Press `Enter` to open chat and select World, Everyone, Party, or a player on the left. With the composer focused, `Enter` sends and `Shift+Enter` inserts a line break. Open the player menu from an avatar or the top-right control to view player details, request a teleport, or block and unblock the conversation. Blocking prevents direct messages in both directions. A teleport request lasts five seconds and the sender can make one every five seconds. The recipient can accept, decline, or decline requests from that sender for a minute. Click your own message within two minutes to recall it, then use **Edit again** to restore its text to the composer.

The server stores World chat in the save under `xero_quest_journal/chat_history/_world.json`. Everyone, Party, and private messages use `_all.json`, `_<party-id>.json`, and `<player-uuid>.json` in `config/xero_quest/chat_history/`. Party files store the team ID and display name. Private conversations combine the two players' outgoing records. Each file retains the latest 2,000 records.

New messages fade into the lower-left HUD on a 60% transparent background and fade out after about five seconds. Enter restores the last conversation for the current world or server. Offline contacts stay in the sidebar with half-opacity portraits, and their history remains available. The World channel records player arrivals using the same server timestamp as the HUD notice.

Use the wheel or drag to scroll either pane. The lists bounce back when released at an edge. Hover over a message to highlight its avatar, name and bubble together. Click the row to open its menu. Click the blank area outside the chat panel, press Esc, or use Back to close chat. The panel slides left and fades out over 200 ms by default.

Use the buttons next to the composer to choose a quick phrase or send a standalone 32×32 transparent emote while keeping your draft. The emote picker settings open the full-screen editor with tabs for groups and favorites. Drag to reorder groups and save up to 32 favorite emotes. Import PNGs in the custom group to share them through the server. Click a received emote to copy its chat reference or save it to favorites.

## Player Profiles and Adventure Rank

Open **Main Menu** from the upper-left corner of the inventory. It slides in from the left and fades in over 200 ms by default. It shows your Adventure Rank, cumulative Adventure XP, and World Level. The edit menu changes your avatar, namecard, nickname, and signature. Signatures support rich text, line breaks, and fullscreen editing, up to 300 characters. Open another player's details from the chat player menu to see their profile in the center of the screen. Green nicknames are set by the player, and blue remarks are personal to the viewer.

Adventure XP is available as a quest reward. The first breakthrough is at rank 10, followed by 25, 30, 35, 40, 45, 50, and 55. Stored XP applies automatically when the corresponding quest is complete. The optional rank 58 breakthrough raises World Level to 9. At rank 60, XP caps at `1,880,200` and each additional XP becomes ten reward units, which you can redeem for loot in Main Menu.

World Level represents a progression stage. At World Level 3 you can lower it by one and later restore the unlocked level. Each adjustment starts a 24-hour cooldown. Authors can create quests with IDs `adventure_breakthrough_1` through `adventure_breakthrough_9` or [bind existing quests](commands.md#adventure-rank).

## Settings and Timeline

Settings has six tabs for general, motion, notifications, appearance, tasks and tools. **Save** commits the draft. **Cancel** asks before discarding changes. Reset the current tab or use the bottom-right control to reset every tab. Appearance has eight theme presets, including Night. Notification settings include HUD placement, size, text scale, minimap avoidance, and separate sounds for mail and Guide Notes. Administrators can distribute sound preferences from settings.

Open the popup timeline from Motion. The mailbox toolbar in edit mode and the settings screen lead to the mailbox timeline. Open Notifications → HUD Layout to edit task notice motion.

1. For mail, search for an event in the top-right selector. Each of the 26 events saves its own animation.
2. Set the duration in the upper-right field. The default is 200 ms, with a range of 100–2000 ms. Drag the playhead across the ruler to scrub.
3. Select a keyframe and set scale, opacity, X/Y, rotation and easing. Drag a property key vertically to edit its value, or drag the object in the preview to position it.
4. Drag a key horizontally in the main lane to retime it. Each clip has fixed start and end times and accepts up to 16 keys. Use the toolbar to add, remove, undo, redo or reset.
5. Use play, pause and loop to check the animation. Editors opened from Settings apply their changes to the parent draft. Save the parent settings to commit them.

Mail notice display time is separate from enter/exit duration. The mail keepsake box, deletion confirmations, anecdote rewards and item details follow the theme selected under Appearance. Reward rarity, item icons and custom reward backgrounds retain their own colors.

## Quest Books and Guide Notes

1. Enable author mode with `/xero_quest edit_mode @s true` using an authorized account.
2. Use the quest-book button in the overview. Search, add a book, or right-click for rename and delete. Preview opens the selected book read-only.
3. Confirm a selection and choose the current world or the current server. The distribution checkbox is selected by default and applies to online players and players who join later.
4. Open Guide Notes and use the top-right add button or item context menu. Notes can be reordered. For a locked note, use the Unlock Guide Note node or `/xero_quest guide_note unlock <id> [players]`. With no player specified, the command targets the executor. The unlock notice can open the note directly.

NeoForge imports legacy `groups/` and `anecdotes/` into the default book on first load. The principal paths are `config/xero_quest/_quests/default/quest_groups/`, `config/xero_quest/_quests/default/anecdotes/`, and `<world>/xero_quest_journal/guide_notes.json`. World data also stores player progress and book selection. Use `/xero_quest reload` after external definition edits.

New worlds start with an empty default quest book. Untouched starter quests from earlier versions are archived in `config/xero_quest/history/`. Edited quests are kept.

## Reuse Translated Text

Open **Settings → Tools → Language Editor**, choose a language, and search by key or translation. Hosts and operators can add, edit, and delete entries. Select an entry and use **Copy reference**, then paste `{lang.chapter.welcome}` into quest titles, descriptions, or other supported text fields. You can reuse a key in multiple places.

The library uses one JSON file per Minecraft language code under `config/xero_quest/lang/`. Here is an example `en_us.json`.

```json
{
  "lang.chapter.welcome": "Welcome to the quest journal"
}
```

The game uses the player's current language first, falls back to `en_us.json`, and displays the original reference if both are missing. After editing the server files by hand, run `/xero_quest reload` to reload and sync the library.

## Author Workflows

| Task | How to do it |
| --- | --- |
| Author quests and rewards | Right-click a quest. Pick conditions and targets, then configure rewards. Collapse, expand or drag to reorder rewards |
| Count item acquisition | Choose cumulative acquisition and verify it with actual in-game pickup or acquisition |
| Unlock or complete another quest | Use the task picker in the corresponding graph node and confirm its target |
| Set chapter entry sounds | Right-click a Journey chapter in edit mode, choose its sound, preview and save. It plays once every time you switch into that chapter, including by sliding |
| Author anecdotes | Open the book and edit entries, records and rewards within the active quest book |
| Send mail | Open Compose from the mailbox's editing controls and fill in the recipient, body and attachments |
| Write scripts | Open the in-game Script Guide from the script editor and search by category, variable, API or example |

Run `/xero_quest start_generate_gui` to generate quests. The default combines progression and exploration, enables recipe branches and preselects available mod namespaces and task types. Filter namespaces, choose task types or tune counts in Advanced. Configure weighted loot tables for item rewards at each difficulty. Experience has a separate control. Generation uses loaded advancement, recipe and world data. Custom machine and script milestones can be authored separately.

See the [generation guide](generation-and-template-library.md), [rewards and conditions](rewards-and-conditions.md), [JavaScript guide](javascript.md), [graph nodes](trigger-conditions.md) and [command reference](commands.md) for IDs and examples.
