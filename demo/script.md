# Presentation video: script and shot list

One video, about 3–3.5 minutes, in Russian, 1920×1200.

**Recording method: voice first, video under it.**
1. Read the whole narration below in one take (or 2–3 full takes and keep the best). Start with 5 s of silence: room tone, to fill gaps on editing. A paragraph break = a slightly longer pause (2–3 s); a slip = stop for a second and reread the whole sentence.
2. In Kdenlive, put the voice on the audio track and add a guide at the start of each scene (cue words in the shot list below).
3. Record each scene as a separate take, screen only, no sound, and lay it under the voice from its guide: trim, speed up, freeze the last frame where the video is shorter than the words.

At the start and end of each take, park the mouse in the bottom-right corner, so cuts do not make it jump.

## Narration

> Почти двести модов. Четверть из них — переводы. И каждый раз, когда хочется начать новую колонию, я час разбираюсь, что тут вообще включено и зачем.
>
> RimSort хорошо сортирует, но не помогает понять, что у тебя есть, и быстро переключаться между наборами модов. Поэтому я написал свой менеджер. Он бесплатный, работает на Linux, Windows и Mac. Покажу, как он устроен.
>
> При первом запуске менеджер сам ищет игру, её настройки и папку модов из Steam, как это делает RimSort. Проверяет каждый путь — остаётся только нажать «Save».
>
> Вот главный экран. Вместо привычных тегов моды разложены по дереву — его 
> структуру придумываешь сам. Всё новое попадает в Sortout, это входящие. Пять 
> папок я предлагаю для начала, но они ни к чему не обязывают: переименовывай, 
> удаляй, вкладывай одну в другую. Слева — карточка мода: картинка, описание и 
> зависимости.
>
> Начну с переводов. Отмечаю перевод вручную: говорю, чей он. И он исчезает из 
> списка. Перевод никуда не делся: он виден в скрытых, а у оригинала появился флажок языка. Включать его отдельно не нужно — он подтянется сам.
>
> Но размечать по одному долго. Кнопка «Match translations» смотрит в файлы модов: какой язык они несут и какие ключи переводят. Вот предложения: соглашаюсь или отказываюсь. Ничего не применяется без моего клика. Пятьдесят пар за минуту вместо вечера.
>
> Что автоматика не нашла, доделываю руками — так же, как в начале. А если связала не то, перевод открывается из карточки оригинала, и там лишнее убирается крестиком.
>
> Дальше — по желанию и для собственного удобства. Создаю папку «Мебель», перетаскиваю туда пару модов. Машины — в свою папку. Перевод едет вместе со своим модом. Через пару вечеров дерево выглядит так.
>
> Теперь сборки. Сборка — это именной набор галочек поверх дерева. Самый быстрый способ начать — кнопка «из игры»: текущий список модов становится сборкой. Или собираю с нуля: беру качество жизни, мебель и склады, а машины не беру. Галочка на папке берёт всё внутри. Вкладки переключаются за клик: дерево одно, наборы разные.
>
> Применяем сборку к игре. В ней я отмечал только то, что хочу. Зависимости и переводы менеджер добавит сам, а список отсортирует так же, как кнопка автосортировки в игре. Если не хватает зависимости, он не даст записать сломанный список и покажет, что скачать. Перед записью старый список уходит в бэкап.
>
> Запускаю игру — всё на месте, по порядку, с переводами. Ничего не надо двигать руками.
>
> Ссылка в описании. На Windows и Mac я сам не проверял — если попробуете, напишите, как оно. Спасибо!

## Before recording the video

- [ ] In the **main** app (not the demo): make sure the current game list is saved as a build (⤓ or an existing tab). After recording, apply it to get the game back to normal.
- [ ] In the game, the list you want to show in scene 6 (⤓ "From game") is active. It is read as is.
- [ ] Browser in fullscreen (F11), zoom 130%. Do not move the mouse to the top edge during a take: the toolbar slides out.
- [ ] OBS: canvas and output 1920×1200, 30 fps, MKV, Window Capture (Xcomposite) with Reset Transform; a separate OBS scene with the game window for scenes 0 and 8. Start/stop on a global hotkey.
- [ ] The release link in scene 9 opens and has the packages.
- [ ] Notifications off (Do Not Disturb).

## Demo states

`demo/demo.sh start <state>` restores a state and starts the app on http://localhost:8790; Ctrl+C stops it. To retake a scene, start its state again and reload the page (F5). `demo/demo.sh save <name>` saves the current state (e.g. halfway through a scene, to retake only the second half).

| State | What it is | Scene |
|---|---|---|
| `fresh` | No settings: the welcome page | 2 |
| `setup` | Paths set, empty library: 187 mods in Sortout, nothing marked | 3, 4 |
| `translated` | All your translation marks, folders empty: 138 in Sortout | 5 |
| `sorted` | Your real tree (Furniture, Vehicles, …), no builds: 25 in Sortout | 6 |
| `built` | `sorted` + build "Уютная колония" (QoL + Furniture + Storage: 41 mods) | 7 |

The states live in `~/.local/share/rimmodmanager-demo` (made from your real library; not in git). The game, the mods and `ModsConfig.xml` are real: scene 7 really writes the game's mod list (with a backup in the demo config folder).

---

## Shot list

Each scene starts at the narration paragraph given as the cue. Durations are approximate: the voice decides.

### Scene 0. Hook — ~8 s · cue «Почти двести модов»

Screen: the game's Mods menu with a long list; scroll it slowly from top to bottom. Half of it is "… rus", "… Russian".

### Scene 1. Idea — ~17 s · cue «RimSort хорошо сортирует»

Screen: title card "RimWorld Mod Manager" (made in Kdenlive), or the app's main screen (state `sorted`) slowly scrolling.

### Scene 2. First launch — ~15 s · cue «При первом запуске» · state `fresh`

1. Open http://localhost:8790. The welcome page: five paths, each with a green check.
2. Hover over "Game folder", then "Steam Workshop mods" (1 s each).
3. Click **Save** (on the word «Save»). The main screen opens (scanning takes a moment; cut the wait).

### Scene 3. Main screen and the tree — ~25 s · cue «Вот главный экран» · state `setup`

1. Pause on the whole screen 2 s: tabs (empty), details panel on the left, tree on the right; Sortout (187) is open.
2. Point at the folders above Sortout: Library, QoL, Tools, UI, UX (all empty).
3. Under «переименовывай, удаляй, вкладывай»: right-click an empty area of the tree → **New folder** → type a name → Enter.
4. Click a mod with a nice preview (e.g. **Vanilla Furniture Expanded**): the details panel shows preview, description, "Requires".

### Scene 4. Translations — ~50 s · state `setup` (start it again: drops the folder made in scene 3)

**4a. By hand** · cue «Начну с переводов»
1. In Sortout, click **Almost There! rus**.
2. In the details panel: **Mark as translation of…** → type `Almost` → pick **Almost There! Fork**.
3. The translation is gone from Sortout. Show **Almost There! Fork**: it now has a "+🇷🇺" flag.
4. Tick **show hidden** in the header: the translation shows up under its original. Untick it.

**4b. Automatically** · cue «Но размечать по одному долго»
1. Click **Match translations** (header). The dialog "Translations found in Sortout" (≈50 suggestions).
2. Accept 3 with **✓** at normal speed. Dismiss one with **×**, if one looks wrong.
3. Go through the rest (**✓** / **×**); leave **Rus Quick Stockpile Creation** ("no original found") alone. *Edit: ×8 under «Пятьдесят пар за минуту».*
4. **Back to tree**.

**4c. What automation missed** · cue «Что автоматика не нашла»
1. In Sortout, click **Rus Quick Stockpile Creation** → **Mark as translation of…** → `Stockpile` → **Quick Stockpile Creation**.
2. Click **Fortifications - Industrial** → in "Translations" click **Fortification - Pack Rus** → its "Translation of" list: **×** next to each original, **Add original…** (point, do not click).

### Scene 5. Folders — ~25 s · cue «Дальше — по желанию» · state `translated`

1. Right-click an empty area of the tree → **New folder** → type `Furniture` → Enter.
2. In Sortout, Ctrl+click **Bunk Beds**, **Small Furniture**, **Wall Sun Lamp** → drag them onto **Furniture**.
3. Right-click **Vanilla Vehicles Expanded** → **Move to …**, or create `Vehicles` the same way and drag 2 mods.
4. *Edit: hard cut* under «Через пару вечеров» to state `sorted` (start it, reload the page): the full tree, Sortout down to 25.

### Scene 6. Builds — ~35 s · state `sorted`

**6a. From the game** · cue «Теперь сборки»
1. Click **⤓** next to "+". A tab "From game" appears (if a "Not on disk" dialog pops up, click OK). Press Enter to keep the name.
2. Scroll the tree a bit: the ticks follow the game's list.

**6b. By hand** · cue «Или собираю с нуля»
1. Click **+** → type `Уютная колония` → Enter.
2. Tick the **QoL** folder checkbox (whole folder), then **Furniture**, then **Storage**. Leave **Vehicles** unticked.
3. Untick one mod inside QoL: the folder checkbox turns to "partly".
4. Click the **From game** tab, then back to **Уютная колония**: the ticks change, the tree stays.

### Scene 7. Apply — ~25 s · cue «Применяем сборку» · state `built`

1. With the **Уютная колония** tab open, click the big **Apply** button at the bottom right of the tree.
2. Pause on the dialog 3 s: Selected 41, Dependencies +4, Translations +16, Total 62. Point at the line about the backup.
3. Click **Apply** in the dialog → "Wrote 62 entries … Backup …". Pause 2 s.

### Scene 8. Payoff — ~10 s · cue «Запускаю игру»

Screen: start RimWorld → Mods menu. Scroll the list: everything is there, in order, no red marks. (Cut the game's loading.)

### Scene 9. Outro — ~10 s · cue «Ссылка в описании»

Screen: title card: `github.com/apomelov/rim-mod-manager` · "Releases: Linux · Windows · macOS, Java не нужна".

---

## Editing notes (Kdenlive)

- Project profile 1920×1200, 30 fps.
- Voice on the audio track; a guide per scene (Timeline → Guides → Add Guide) named after the scene. Subtitles → Speech recognition (Whisper) puts the text on the timeline, which helps to find the cues; fix the mod names by hand if you keep the subtitles.
- Takes on the video track from their guides. Video shorter than the words: freeze the last frame or slow the speed-up. Video longer and it cannot be sped up: split the voice in a pause between sentences and insert a piece of the room tone.
- Speed: right-click a clip → Change Speed (×4…×8). Add a small "×8" text in a corner over it.
- Export: MP4 (H.264), 1920×1200.
