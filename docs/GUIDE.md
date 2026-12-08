# 🧭 Klipp Lab guide - from your file to a finished video

New to Klipp Lab, log or RAW video? Start here. Find the kind of file you have, follow its steps, grade it, export it.
Everything here works on the phone, offline. Tip: **hold any button, tool or slider name for a moment** to see what it
does.

Screenshots from a Xiaomi 17 Ultra (home scenes blurred). The Edit, Color, Title and Captions screenshots are
Flabbjaxaren's, from Klipp's own docs.

- [1 · What kind of file do I have?](#1--what-kind-of-file-do-i-have)
- [2 · Normal video (SDR)](#2--normal-video-sdr)
- [3 · HDR video: HLG, PQ, Dolby Vision](#3--hdr-video-hlg-pq-dolby-vision)
- [4 · Log video](#4--log-video)
- [5 · RAW video](#5--raw-video)
- [6 · Editing on the timeline](#6--editing-on-the-timeline)
- [7 · Speed, slow-mo, freeze and reverse](#7--speed-slow-mo-freeze-and-reverse)
- [8 · Motion, keyframes and layers](#8--motion-keyframes-and-layers)
- [9 · Transitions and effects](#9--transitions-and-effects)
- [10 · Titles and captions](#10--titles-and-captions)
- [11 · Sound](#11--sound)
- [12 · Grading in a few steps](#12--grading-in-a-few-steps)
- [13 · Film (spektrafilm)](#13--film-spektrafilm)
- [14 · Exporting](#14--exporting)
- [15 · Projects and backups](#15--projects-and-backups)
- [16 · Common problems](#16--common-problems)
- [17 · Words you'll see](#17--words-youll-see)

---

## 1 · What kind of file do I have?

<p><img src="guide/02-import-badges.jpg" width="260"> <img src="guide/01-clip-details.jpg" width="260"></p>

Open a project and tap **Import**. Each card has a badge that says what the file is:

| Badge | What it is | Go to |
|---|---|---|
| *(only the codec, e.g. HEVC)* | Normal video | [2](#2--normal-video-sdr) |
| **HLG**, **PQ** | HDR video | [3](#3--hdr-video-hlg-pq-dolby-vision) |
| **DOLBY VISION** | HDR video with Dolby Vision metadata | [3](#3--hdr-video-hlg-pq-dolby-vision) |
| **LOG**, or the curve's name (S-LOG3, APPLE LOG 2, I-LOG…) | Log video | [4](#4--log-video) |
| **MCRAW**, **RAWR**, **CRAW**, **DNG** (RAW tab) | RAW video | [5](#5--raw-video) |
| **10-BIT** | 10 bits per colour: more room to grade | - |

**ⓘ Clip details:** select a video and tap the **ⓘ** beside the sort button for everything the file says about
itself: size, duration, bit rate, the device that recorded it, codec, frame rate, bit depth, colour (primaries,
transfer, range), HDR, the sound, the log curve Klipp Lab found, and, for Dolby Vision, the clip's brightness in nits
read from its own metadata (brightest frame, frame averages, mastering display). Not for RAW clips.

The chips at the top filter the list: **All**, **RAW**, **Pictures** (photos, for stills in the edit), **Log**. **Newest** changes the sort, **Files
app** opens a file from anywhere on the phone.

---

## 2 · Normal video (SDR)

The camera's standard mode, most phones, most apps, anything downloaded.

1. Import it and edit. Nothing to set up.
2. Colour is optional: a node with Wheels, Curves or Adjust is enough (see [12](#12--grading-in-a-few-steps)). No OpenDRT
   needed - the picture is already finished.
3. Export as **SDR · Rec.709** (see [14](#14--exporting)).

---

## 3 · HDR video: HLG, PQ, Dolby Vision

The 17 Ultra's HDR and Dolby Vision video modes, and other phones' HDR video. These are already **finished pictures**,
made for HDR screens: brighter highlights than normal video.

**To keep them HDR** - cut, trim, add music, titles, without changing the colour:
- Export → Color → **HDR · keep (HLG/HDR10)**, or **Dolby Vision · keep HDR** on a phone with a Dolby Vision encoder
  (the 17 Ultra has one). Dolby Vision gets new metadata made from the exported frames.

**To make a normal version for every screen:** Export → Color → **SDR · Rec.709**. The HDR is tone mapped down.

**Grading them:** graded with nodes, an HDR clip reaches the grade converted to SDR (it starts from Rec.709 video). For
the most room to grade, record in log instead ([4](#4--log-video)).

> The preview on the phone shows SDR; the HDR export is brighter on an HDR screen (Google Photos shows it as HDR).

---

## 4 · Log video

Log video looks **flat and grey on purpose**: it keeps the most light and colour in the file, to be graded later. It
always needs a conversion to look normal - in Klipp Lab, an **OpenDRT** node.

### Where log comes from

| Source | What Klipp Lab does |
|---|---|
| **Xiaomi LOG** (stock camera or George Kiarie's camera mods) | The file doesn't say which curve. Set it once: **Settings → Pipeline → Xiaomi LOG clips** - **S-Log3** for George Kiarie's mods, **Mi-Log** for the stock camera. |
| **MotionCam log exports** | MotionCam writes the curve only in the file's name: keep the name as it is. Found automatically: V-Log, LogC3, DaVinci Intermediate, ACEScct, S-Log3, Apple Log 2. Export each curve with its own gamut. |
| **Apple Log 2** (iPhone, MotionCam) | Read from Apple's own tag in the file. |
| **Insta360 I-Log** (X6, Luna) | Read from the camera's own file. 360 clips: reframe them to a flat video in Insta360's app first - see the I-Log guide in the README. |
| **GoPro GP-Log2** | Suggested for a clip straight from the camera. |
| **DJI D-Log / D-Log2**, **vivo Log** | Recognized from the clip. |
| Anything else (S-Log3, V-Log, LogC3/LogC4, F-Log2, Log3G10, DaVinci Intermediate, ACEScct, T-Log…) | Pick the curve by hand in the clip's EI chip (**Shot in**). |

### Steps

1. **Import** the clip. Its card says LOG (or the curve).
2. Open the **Color** page. The **EI chip** at the start of the node chain holds:
   - **Shot in:** the clip's log curve. It must be the one it was recorded in - the wrong one gives wrong exposure and
     colours.
   - **Shot at EI / Rated at EI:** brighten or darken in light stops, as on a cinema camera. Fix exposure here rather
     than with curves.
   - White balance.
3. Make sure the **last node** has **OpenDRT**: LUT → Display transform **On**. It turns the log picture into the
   finished one. A new OpenDRT starts from the clip's curve.
4. Grade in the nodes **before** OpenDRT ([12](#12--grading-in-a-few-steps)).
5. Export: **SDR · Rec.709**, or for HDR screens **HLG · OpenDRT** / **Dolby Vision · OpenDRT** - the same grade gives
   both ([14](#14--exporting)).

<p><img src="guide/12-settings-xiaomi.jpg" width="240"> <img src="guide/03-ei-chip.jpg" width="240"> <img src="guide/04-opendrt.jpg" width="240"></p>

More on OpenDRT (Look, Tonescale, Mid grey, white point, Display): see the OpenDRT guide in the README.

---

## 5 · RAW video

RAW is the sensor's data before the phone makes a picture: the most room to grade, the largest files. Klipp Lab
**develops** it on the phone into a log video, then you work with it as log ([4](#4--log-video)).

| Kind | Recorded by | Badge |
|---|---|---|
| `.rraw` | Rawr (Rawr 17U fork) | RAWR |
| `.mcraw` | MotionCam | MCRAW |
| DNG folders (and PhotonCamera's ZIP) | camera apps that record DNG sequences | DNG |
| `.CRAW` | Cinematic RAW Studio (Android 12+) | CRAW |

### Steps

1. **Add the folder once:** Import → **RAW** tab → **Add source** → the folder your app records into (MotionCam:
   `Documents/MotionCam`, Rawr: `Documents/Rawr RAW`, a camera app's DNG folder, Cinematic RAW Studio: its own folder). Add as many as you like; **×**
   removes one. Every RAW clip in them shows, newest first. **All kinds / RAWR / MCRAW / DNG** filter the list.
2. **Rotation:** **Auto** stands each clip as it was shot. 0° / 90° / 180° / 270° turn the selected clips by hand.
3. Select clips and tap **Import**. **Develop RAW video** opens:

| Option | What it means | If unsure |
|---|---|---|
| **Log profile** | The log the RAW becomes (S-Log3, LogC4, F-Log2, DaVinci Intermediate…). The clip's OpenDRT node starts from it, so any one works. | S-Log3 |
| **Exposure index (EI)** | How bright it's developed. Auto, or a value: higher is brighter. Can be changed later. | Auto |
| **Quality** | **Standard**, or **High** - bigger files. | Standard |
| **Quick import** | **Quick first**: a half-size clip at once to edit with, the full size follows in the background and replaces it by itself. **Full size at once**: waits for the full develop. | Quick first |

4. The clips go on the timeline. Each starts with an OpenDRT node from its log. Grade as log ([4](#4--log-video)).

<p><img src="guide/16-raw-tab.jpg" width="260"> <img src="guide/15-develop-raw.jpg" width="260"></p>

### Changing the exposure later (Develop at EI)

Color → the clip's **EI chip** → pick an EI. It shows at once as a **preview** ("Preview only - tap Develop to put it
into the file"). Tap **Develop** to develop it again from the RAW at that EI; the clip switches when it's done and
keeps its grade. A pasted grade carries the EI to other RAW clips.

<p><img src="guide/05-develop-at-ei.jpg" width="260"></p>


### Good to know

- RAW develops take space: **Settings → Storage** shows how much, with a Clear. After Clear, the clips that used them
  are offline until the RAW is imported again.
- Developing needs a 10-bit HEVC encoder (the 17 Ultra has one).

---

## 6 · Editing on the timeline

<p><img src="screenshots/edit.png" width="260"></p>

Up to six video and ten audio tracks. Everything can be undone (**two-finger tap = undo, three = redo**).

**Touch gestures**
- **Cut:** swipe down through a clip (slide back up before you let go to cancel).
- **Trim:** drag a clip's edge - a loupe and a two-frame view show the exact frame.
- **Move:** long-press a clip to lift it, then drag.
- **Zoom:** pinch the timeline. **Scrub:** on the ruler or the picture; slide the finger down for ½, ¼, ⅛ speed.

**Useful tools**
- **Speed, slow-mo, freeze, reverse:** see [7](#7--speed-slow-mo-freeze-and-reverse).
- **Close gaps:** on a track or after a clip, pulls the clips together.
- **Copy / Paste** clips, **Copy grade / Paste grade** on the Color page.
- **Frame rate:** a new project takes the nearest standard rate of a phone clip (59.6 fps → 60).
- **Sync by sound:** lines up a camera clip with a separate recorder.
- **Text-based editing:** speech recognition on the phone turns the sound into text; delete words to cut the video,
  remove pauses and filler words.
- **More for later:** insert / overwrite from a source monitor (tap a clip in Media), ripple, roll and slip trims,
  compound clips, markers (also on the music's beat).

**Simple mode** (Settings → Experimental): a beginner face on the same editor - a strip of thumbnails and five buttons
(Add, Sounds, Text, Filter, Format). Same project, switch any time. Details in [simple-mode.md](simple-mode.md).

---

## 7 · Speed, slow-mo, freeze and reverse

Select a clip → **Speed** in the bar at the bottom. Speeds are in percent: 100 % is normal, 50 % half speed, 200 % twice as fast.

| Option | What it does |
|---|---|
| **25 % · 50 % · 100 % · 150 % · 200 % · 400 %** | One tap |
| **Slow-mo 120→24** (the clip's rate → the project's) | A high-frame-rate clip at the project's rate, every recorded frame used once: real slow motion, no repeated frames (120 fps in a 24 fps project = 20 %, in 30 fps = 25 %) |
| **Custom…** | Type any speed from 5 to 1000 %, or the clip's new length as timecode (412 = 4 s 12 frames, +12 = 12 frames longer) |
| **Ramp** | The speed changes smoothly along the clip: **Slow-mo in the middle**, **Into slow-mo**, **Out of slow-mo**, **Fast in the middle** |
| **Freeze** | Holds one frame as a still picture |
| **Reverse** | Plays the clip backwards |

<p><img src="guide/06-speed.jpg" width="260"></p>

For the smoothest slow motion, record at a high frame rate (120 fps) and use **Slow-mo**, rather than slowing a
normal clip down.

---

## 8 · Motion, keyframes and layers

Select a clip and tap **Picture** in the bar at the bottom:

| Tab | What it does |
|---|---|
| **Position** | Position X / Y, Scale, Rotation - or drag, pinch and rotate directly in the picture. **Movement** presets: **Zoom in**, **Zoom out**, **Punch-in**, **Shake** - made as ordinary keyframes you can still change |
| **Crop** | What of the picture shows |
| **Blend** | Opacity, and the blend mode with the tracks below |
| **Keying** | Green screen: green or blue, with Tolerance, Softness and Spill removal - put the clip on a track above what should show through |
| **Mask** | Rectangle or ellipse, Invert, with keyframes and tracking |
| **Stabilize**, **Motion blur** | The camera's movement steadied, or smeared as from a 180° shutter |
| **Fade** | In and Out |

A clip's sound level: **Volume** in the same bar.

**Keyframes** (any value that can move over time):
1. Tap the **stopwatch** before the value's name (**Animate**): it lights up - the value now changes over time.
2. Move the playhead and change the value: it goes into a keyframe at the playhead. Repeat for each change.
3. Next to the name: **◀ ▶** jump to the previous / next keyframe, **◆** adds or removes the keyframe at the playhead.
4. Under the slider, a lane shows the keyframes as diamonds: tap to jump there, drag one to move it, **long-press** for
   its menu - **Interpolation** (**Linear**, **Easy ease**, **Ease in**, **Ease out**, **Hold**) or remove.
5. **Show graph** gives the value as a curve: drag a point to change the value, a handle for a softer or sharper move.

<p><img src="guide/07-keyframes.jpg" width="260"></p>


**More:** **Auto reframe** (a clip zoomed to fill the frame and
following the face - e.g. 16:9 footage in a 9:16 project), **Follow person** (tap a person in the picture), **Motion
blur** from the clip's own motion, as from a 180° shutter. **Drag to reframe** a filling clip on the monitor: it stops
at the frame's edge, so no black shows.

---

## 9 · Transitions and effects

**Transitions:** tap the cut between two clips on the same track (cut a clip by swiping down through it), and the **Transition** bar opens with its length (0.5 s, 1 s, 2 s) and: **Cross dissolve**, **Dip to black**, **Dip to white**, **Cinema** (night falls),
**Push**, **Zoom**, **Whip**, **Whip vertical**, **Rotate**, **Light leak**. Fades at a clip's start and end: Picture → **Fade** (In / Out).

<p><img src="guide/08-transitions.jpg" width="260"></p>

**Picture effects** live in the Color page's nodes, so they can be combined and keyframed like a grade:

| Effect | Where |
|---|---|
| **Blur**, **Vignette** (darkens the edges), **Noise reduction** | Color → a node |
| **Window** (a shape, tracked on a face or object) | Color → a node: limits any correction to one area |
| **Qualifier** | Color → a node: changes one colour only (skin, sky) |
| **Look** | Color → a node, or over the whole timeline |
| **Film**: grain, halation, diffusion filters | Color → a node ([13](#13--film-spektrafilm)) |
| **Motion blur** | From the clip's own motion, as from a 180° shutter |
| **Keying** (green screen), **Blend**, **Mask**, **Stabilize** | Picture ([8](#8--motion-keyframes-and-layers)) |

**Sound effects:** see [11](#11--sound).

---

## 10 · Titles and captions

### Titles

<p><img src="screenshots/title.png" width="260"></p>

Add a title in three steps: **1 · Text**, **2 · Look**, **3 · How it comes in**.

| Template | Looks like |
|---|---|
| **Lower third** | Name and role, bottom left |
| **Chapter card** | Large heading in the middle |
| **Credits roll** | Credits rolling upwards for the whole title (lines ending in a colon become small headings) |
| **Free text** | Your own text, anywhere |

- **Style:** size, Bold, Italic, ALL CAPS, text colour and opacity, letter and line spacing, width, **Drop shadow**
  (angle, distance, softness, colour), **Background plate** (colour, corners, padding), accent.
- **Entrance:** **Slide**, **Bounce**, **Scale**, **Fade** or None.
- **Follow an object:** draw a box around something in the picture and the title follows it (optionally scaling and
  rotating with it), or pick a window tracked on the Color page.
- **Pin to a surface:** drag the text's corners onto a sign or a wall so it looks painted on, then **Track the
  corners** so it stays there while the camera moves.

### Captions

<p><img src="screenshots/captions.png" width="260"></p>

- **From speech:** **Auto-generate captions** - speech becomes text on the phone, nothing is sent anywhere. Whisper in
  about 100 languages (a one-time model download).
- **Write:** type what is said; each line goes in at the playhead and the next follows on.
- **Import SRT / VTT** from a file. **Export** a caption track as an **.srt** file.
- Captions show in the picture and are burned in on export. Their style is set per caption track.

---

## 11 · Sound

- **Volume lines** on the clips: tap for a keyframe, drag the line or a keyframe, double tap to delete.
- **Mixer** with automation, **Loudness** measurement, **Ducking** (the music goes down under speech).
- **Effects:** tap **Audio** at the top → **Effects**; pick a track (A1, A2…) and add an effect - it applies to every clip on the track, after each clip's own effects:

| Effect | What it does |
|---|---|
| **Noise reduction** | Removes background noise (fans, traffic, wind, hiss) - also under the speech |
| **Speech enhance** | Clearer speech: removes the noise, lifts the voice and evens out the level |
| **EQ** | Shapes the tone: bass, mids and treble (drag the points on the curve) |
| **Compressor** | Evens out loud and quiet parts |
| **Limiter** | A ceiling for the level - nothing clips |
| **Voice pitch** | Higher or lower voice without changing its speed |
| **Echo**, **Chorus** | Repeats the sound / a thicker, doubled sound |

<p><img src="guide/14-sound-effects.jpg" width="260"></p>

- **Voice-over** (record over the picture), **Text to speech** with the phone's voices, built-in **sound effect
  packs**, **sync by sound** with a separate recorder.

---

## 12 · Grading in a few steps

<p><img src="screenshots/color.png" width="260"></p>

The Color page works with **nodes**, left to right, each on the result of the one before - as in DaVinci Resolve. For a
full walk-through: **Settings → Grading for beginners** (Steps, Film, LUTs, Tips).

1. **Node 1 - correct:** **Wheels** - Offset moves all tones (on log that's exposure), Lift the darks, Gamma the
   midtones, Gain the brights. Get exposure and white balance right first.
2. **Node 2 - the look** (optional): **+** adds a node. **Curves**, **Adjust** (saturation…), **Qualifier** to change
   one colour only (skin, sky), **Window** for one area.
3. **Last node - OpenDRT** for log and RAW ([4](#4--log-video)).

Tools that help:
- **Scopes:** **Waveform**, **RGB parade**, **Vectorscope** - they show the levels honestly when your eyes have got used
  to the picture.
- **Compare:** the picture against a still, or the clip without its grade.
- **Copy grade / Paste grade:** clips from the same shoot usually need the same base.
- **LUT browser:** Color → a node → **LUT** shows previews of the current frame through each LUT, in groups; import
  `.cube` files or a `.zip` of them.
- **LUTs:** a log-to-Rec.709 LUT does OpenDRT's job - use one or the other, never both. A creative LUT made for log goes
  in a node **before** OpenDRT.
- **Film:** see [13](#13--film-spektrafilm).

---

## 13 · Film (spektrafilm)

**Film** (a tool in a node) simulates analog film from its spectral data (spektrafilm by Andrea Volpato et al.): the
picture exposes a negative that is developed and printed on paper (slide film is scanned directly), with grain,
halation and diffusion. Two ways to use it:

| Mode | What it does | With OpenDRT | Export |
|---|---|---|---|
| **Whole film** | The film's and paper's colours and contrast, grain, halation, diffusion - the whole finished look | No: it's the last rendering. Put it in the **last node**, no OpenDRT with or after it | SDR only |
| **Effects only** | Just grain, halation, diffusion, glare and sharpness - your own colours stay | Yes: the node can go anywhere, OpenDRT keeps the colours | SDR or HLG |

<p><img src="guide/09-film.jpg" width="260"></p>

- **Choosing:** the cards show the current frame through each film, paper and filter. **Tap** one to use it, **hold**
  it to see it on the big picture without changing anything.
- **Input colour space:** the film must read the clip as it was recorded. A log clip read as Rec.709 comes out flat
  and pale - the Film tool says so when they differ.
- **Film format:** a smaller format means larger grain and wider halation relative to the picture.
- **Effects only → Grain and halation of:** the stock decides only the grain and how light spreads, not the colours.
- **Filters** (diffusion): Pro-Mist (broad pastel veil), Black Pro-Mist (compact warm halo, deep blacks), Glimmerglass
  (thin, sharp, faint long tail), CineBloom (across the whole picture, warm, retro).

---

## 14 · Exporting

Tap the export arrow (top right). Exports are saved in `Movies/Klipp`, or in the folder chosen under **Save to**.

| Setting | Choices | Pick |
|---|---|---|
| **Color** | **SDR · Rec.709** - looks right everywhere | sharing anywhere |
| | **HDR · keep (HLG/HDR10)** / **Dolby Vision · keep HDR** - the clips' own HDR, ungraded | HDR clips, cut only |
| | **HLG · OpenDRT** / **Dolby Vision · OpenDRT** - HDR from your grade | graded log or RAW, for HDR screens |
| **Codec** | **H.264** plays almost everywhere · **HEVC** half the size, needed for HDR · **AV1** smallest, newer devices | HEVC |
| **Bit depth** | **8-bit** like most files · **10-bit** smoother gradients, holds up to more colour correction · Auto: 10-bit if any clip is 10-bit | Auto |
| **Quality (bitrate)** | Low, Standard, High, Max, or Custom Mbps | Standard / High |
| **Resolution, Frame rate** | The project's, or another | Project |
| **Audio** | With audio / No audio | - |

<p><img src="guide/10-export-color.jpg" width="260"> <img src="guide/11-export-video.jpg" width="260"></p>

**HLG and Dolby Vision from a grade:** clips whose grade ends in an OpenDRT node get the full HDR range. Everything else
(ungraded clips, a film or LUT last, titles, captions) goes in converted from SDR. The export says which clip doesn't
end in OpenDRT, and why.

**Dolby Vision 8.4** plays as HLG where there's no Dolby Vision: it works on every HDR screen.

---

## 15 · Projects and backups

- Projects live **inside the app**. Back them up with their media before uninstalling or moving to another phone:
  Projects → long-press → **Back up to a folder…** or **Save a project package with media…**
- Updates install over the old version and keep your projects.
- Exports stay on the phone (`Movies/Klipp`), separate from the project.

---

## 16 · Common problems

| Problem | Why | Fix |
|---|---|---|
| Grey, flat picture | A log clip with no OpenDRT, or OpenDRT switched off | Last node → LUT → Display transform On ([4](#4--log-video)) |
| Wrong exposure or colours on log | The wrong curve in **Shot in** | Set the clip's real curve in the EI chip; for Xiaomi LOG check Settings → Pipeline → Xiaomi LOG clips |
| Too much contrast and colour | A log-to-Rec.709 LUT and OpenDRT together | Keep one of them |
| HLG or Dolby Vision · OpenDRT greyed out | A clip's grade doesn't end in OpenDRT, a film over the whole picture, or a look on the timeline | The export's note names the clip and the reason |
| RAW clip still half size | The full develop is still running (Quick first) | Wait: it replaces itself |
| RAW clip offline | Its develop was cleared in Storage | Import the RAW again |
| Phone full | Renders, proxies, caches and RAW develops | **Settings → Storage**: what the app keeps on the phone, with a Clear for each kind |
| Clip names like `28.mp4` | Imported through the system photo picker, which hides names | Import from Klipp's own picker or the Files app |

<p><img src="guide/13-storage.jpg" width="260"></p>

Still stuck? Ask in the Telegram group, or open an issue on GitHub with the app's version and what you did.

---

## 17 · Words you'll see

- **SDR** - normal video, for every screen. **Rec.709** is its colour standard.
- **HDR** - video with brighter highlights, for HDR screens. **HLG** and **PQ** (HDR10) are its two kinds.
- **Dolby Vision** - HDR with extra metadata per frame that tells the screen how bright each frame is.
- **Log** - a flat recording that keeps the most light and colour, to be graded. Each brand has its curve (S-Log3,
  Apple Log 2, Mi-Log…).
- **Gamut** - the range of colours a log format uses (S-Gamut3.Cine, Apple Wide Gamut…). It goes with its curve.
- **RAW** - the sensor's data before the phone makes a picture. Developed into log in Klipp Lab.
- **EI** (exposure index) - brightness in stops, as on a cinema camera. Rated higher = brighter.
- **OpenDRT** - Jed Smith's display transform: turns log into the finished picture, for SDR or HDR.
- **Node** - one step of the grade. Nodes work left to right.
- **LUT** - a table that maps colours to other colours: a conversion or a look.
- **Keyframe** - a value at one moment; between two keyframes the value moves from one to the other.
- **Halation** - the red-orange glow film shows around bright lights.
- **10-bit** - 1024 steps per colour instead of 256: smoother skies, more room to grade.
- **Nits** - brightness on a screen. Normal video is made for about 100, HDR goes to 1000 and more.
