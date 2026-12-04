# NeoForge Update Guide

[简体中文](../current-neoforge.md) | **English** · [Documentation](README.md) · [New 1080p gallery](../current-gallery.md)

This guide covers `0.2.8-neoforge.1` for Minecraft 1.21.1 NeoForge on Java 21. Back up `config/xero_quest/` and the world save, then install the core JAR in `mods`. Keep one core JAR per instance. Servers and clients should run matching mod versions.

## Player Shortcuts

| Goal | Where to go |
| --- | --- |
| Read quests and claim rewards | `J` → journal or overview → quest details |
| Track a quest | Select it and press `F`, or use Track below the details |
| Follow a series | Turn on Focus in the lower-right corner and confirm. Eligible quests in the group or linked follow-ups can be tracked as you progress |
| Browse Journey, Legendary Quests or Anecdotes | Use the categories in the overview |
| Read Guide Notes | Use the top-right overview button or click a new note notice |
| Read mail and claim attachments | Press `F8` |
| Configure themes, sounds and the HUD | Run `/xero_quest open settings` |

Completed quests with pending rewards remain in progress until claimed. Completion notices temporarily take the bottom tracking slot. Tracking returns when the notice finishes. Swipe or scroll horizontally through anecdote rewards. Hover highlights a reward. A full click or keyboard confirmation opens it, and clicking outside closes the overlay.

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
