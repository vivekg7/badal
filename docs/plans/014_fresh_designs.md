# 014 — Fresh designs, colours from a photo, new patterns, tap for next

Status: planned (2026-12-16). Built on the Android 17 emulator (2026-12-16):
step 1, the nine patterns and fluted glass, from contact sheets; step 2,
colours from a photo and harmonies; step 3, generating albums, Clear
unstarred designs and Not this one; step 4, double-tap for next, home screen
only. The Galaxy A35 is still to be tried.

## Problem

Installs grew in December 2026, so Vivek asked what the leading wallpaper
apps offer that Badal doesn't. The study covered about 25 apps: changers
(Wallpaper Changer, Muzei, Paperize, Wallshow), catalogues (Zedge, Wallcraft,
Backdrops), generators (Tapet, Canwasa), and Pixel's and Samsung's own.
Several things came up again and again:

- **Generators make a new design at every change.** That is all Tapet does,
  with about 4M installs, and 93 of its patterns are paid. Users like the
  endless variety and likes that steer what comes next. They dislike patterns
  that grow "sterile", and a redesign that lost their likes. Badal already
  draws designs, but only when asked.
- **Tap the wallpaper for the next picture.** Muzei, Paperize and iOS have
  it. Pixel's coming Photo Shuffle (seen in Android 17 beta code) changes on
  tap.
- **Take the current picture out of rotation in one tap** (Wallshow,
  Paperize issue #604).
- **A palette from your own photo** (Tapet, Tintopia).
- **More patterns.** A survey of pattern generators (haikei, fffuel, hero
  patterns), traditional patterns and 2026 wallpaper trends turned up about
  25 families that Badal's 75 lack.

Asked for next, in a later plan: fixed times and dates (daily at 07:00,
yearly days), quiet hours, intents for Tasker and MacroDroid, and Fit over a
plain colour.

## Decisions

### Fresh designs: an album that draws its own pictures

**A generating album** (`Album.maker: Maker?`; null is an ordinary album).
`Maker` holds the patterns it may use (empty means all) and its colours (null
means any of the 28 palettes, else the user's own list). An album is the
right unit:

- A screen, a time range or a mode can name it like any album.
- Its pictures show in its grid, where they can be starred, framed and viewed.
- Everything after drawing (Darken, Blur, the shade, the crossfade) needs
  nothing new.

**Each change draws one new design into the album, under a new id, and shows
it.** Rendering takes 0.05–1 s, the same budget as adding a design (plan 005),
and the screen-off path already spends about a second setting a bitmap.

- Ids still name the same pixels: nothing is ever redrawn in place.
- The new picture goes last, and a generating album always shows its newest
  picture. So Previous walks back through earlier designs with no new code.
- With "Different on each screen" on, home and lock each get their own.
- A lock screen set to "Same as home" copies home's design.

**The engine adds to a generating album itself.** The rule was that the
engine writes only `homeNow` / `lockNow`. That rule exists so a wallpaper
change can't overwrite a settings change made while it draws. The engine
already writes through `Store.update`, which applies a change to the current
state rather than saving a stale copy. So appending one id, and pruning (below),
can't overwrite anything. The rule in CLAUDE.md becomes: the engine writes the
two Progress values and a generating album's own pictures, nothing else.

**What to draw is pure** (`Presets.fresh(maker, seed, taste)`, tested in
`PresetsTest`). It works like `Presets.random`, limited to the maker's
patterns and colours. Each pattern is weighted by taste:

- weight = (1 + stars) / (1 + rejections), so a pattern liked twice comes up
  three times as often, and one rejected three times a quarter as often;
- stars are the album's starred pictures of that pattern, read from the
  recipe kept beside each (`design/<id>.json`);
- rejections are counted per pattern in `Maker.nots`, because a rejected
  picture is gone.

Starring is the like; no new button is needed.

**Clearing old designs: a setting, on by default** (`State.tidy = true`,
Settings → "Clear unstarred designs"). Vivek asked for it.

- **What goes:** after each new design, a generating album's pictures beyond
  the newest ten, unless starred or on a screen now (`Plan.tidy`, pure,
  tested).
- **Why keep ten:** Previous and starring after the fact still work for a
  while. Ten PNGs are at most about 30 MB.
- **Old ids:** `Plan.back` already skips pictures whose file is gone, so
  history needs no clean-up.
- **What is never cleared:** designs added by hand from the Designs tab. The
  user chose those.
- **Turning it on** clears once straight away.
- **With it off:** the album keeps every design until the user removes them.

Help says this, and that a star keeps a design.

**Where it lives:**

- **Albums tab:** "New album" offers "Fresh designs". It creates a
  generating album with all patterns and any colours.
- **The album's page** has two settings in place of "Add":
  - Patterns: all, or chosen in the pattern picker, many at once.
  - Colours: any, or your own (the designer's colour row, including From a
    photo, below).
- Adding photos to a generating album isn't offered. Mixed in, they would
  never show, because it always shows its newest.

### Not this one

A button on each screen's page, and in the full-screen viewer when it shows a
screen's current wallpaper. It removes the picture from its album, and the
screen moves on at once.

- **Photos:** the copy is deleted (`Library.remove`). The original stays in
  the gallery.
- **Followed folders:** the album remembers the document (`Album.docs`), so
  the picture doesn't come back.
- **Generated designs:** the pattern's count in `Maker.nots` goes up.
- **Undo:** a snackbar offers it for a few seconds. The file is deleted only
  when the snackbar goes.

**As built (step 3):**

- **Drawing comes before moving on.** `Plan.toDraw` says how many designs
  each generating album needs for the screens about to change; the engine
  draws them, then `Plan.advance` picks with `Plan.newest`, which skips the
  other screen's picture, so two screens changing together each get their
  own. Every path that changes a screen (screen-off, alarms, Next, the tile,
  the widget, a time range or mode switching to the album) goes through it.
  Order is ignored for a generating album.
- **Nothing can be added to a generating album by hand**: no add buttons on
  its page, and Add to album doesn't list it. So "never clear what the user
  added" needs no record of who made each picture. Edit design on one of its
  designs replaces it in place like any other; star it to keep it.
- **`Plan.tidy` also keeps a screen's one picture** (`Rotation.picture`), and
  the engine tidies after each change and when the setting is turned on
  (`Engine.tidyNow`). It counts the newest ten in the album's order, which
  for a generating album is the order they were drawn.
- **Its page shows newest first**, and its tile in Albums and in the album
  picker is its newest design, the one a screen shows.
- **The snackbar lives in `App`**, not the UI: setting a wallpaper changes
  the app's dynamic colours, which recreates the activity, and a snackbar
  held by the old one never showed. It shows at once while the next picture
  draws, for 8 seconds; the picture is removed only after it goes.

### Double-tap for next

`LiveWallpaper` hears taps on empty home-screen space
(`onCommand(WallpaperManager.COMMAND_TAP)`). Two taps within 300 ms, close
together, mean Next for that screen.

- It needs Crossfade, because only a live wallpaper hears taps.
- **The setting** is per screen ("Double-tap for next", `Rotation.tapNext`,
  off by default). It is dimmed while Crossfade is off, and Help says why.
  Plan 006 rejected hiding settings, so it stays visible.
- **Off by default:** a launcher may already use double-tap, to lock the
  screen (One UI, Pixel). Whether the launcher still passes taps on, and
  whether the lock screen passes any, is to be checked on the A35.

**As built (step 4):**

- **Android 17's lock screen passes no taps** to its wallpaper: on the
  emulator, with Badal live there and the keyguard showing, a double-tap did
  nothing. So the setting is offered on the Home tab only. It stays a
  `Rotation` field, so the lock screen can have it later without changing
  saved state, if One UI turns out to pass taps.
- **On the home screen it works** on the emulator's launcher: two taps
  within Android's double-tap timeout and slop move home on, one tap or two
  far apart don't, and with the switch off nothing happens. A third tap
  starts a new pair, so a triple-tap is one Next.
- With a generating album, a double-tap draws a new design.

### Colours from a photo, and harmonies

In the designer's colour rows, beside the swatches:

- **From a photo:**
  - The system Photo Picker needs no permission.
  - The photo is shrunk to 64×64 and clustered into five colours with
    k-means in OKLab (`Palette.of`, pure, about 40 lines, tested on the JVM).
  - The darkest colours fill the background and the rest become the inks;
    the user can change any of them.
  - No androidx.palette: k-means is twenty lines more than we need either way.
- **Harmony:** from the first colour, inks that go with it:
  - complementary, analogous, triadic, split complementary, or shades of
    one hue;
  - worked out in OKLCH so lightness stays even (`Palette.harmony`, pure,
    tested).

A generating album's own colours use the same row.

**As built:**

- **From a photo** sits in the Background row, since it fills both rows:
  the two darkest of five colours fill the background (one, if the photo
  gives fewer than four), the rest the pattern. Colours closer than a
  just-visible step are merged, so a plain photo gives fewer; one that gives
  a single colour gets Shades of it for the pattern, so the pattern shows.
  K-means starts from the lightness quantiles, so a photo always gives the
  same palette.
- **Harmony** sits in the Pattern colours row and replaces the inks. Its
  hue is the first colour, background then pattern, that has one: a black or
  grey background has no hue to turn.
- **Ink lightness** goes to whichever end is farther from the background
  (0.75–0.9 over a dark one, 0.25–0.4 over a light one), all inks alike;
  Shades steps toward the background from there. Chroma is the base's, kept
  between 0.1 and 0.2, and cut to fit sRGB without moving lightness or hue.

### Nine patterns and a fluted-glass finish: 84 patterns, about 392 presets

Each is cheap to draw, about 5–100 ms at 1080×2400. Each fits Size, Weight,
Rotation, the point and the seed, so `Design` needs no new controls. New
geometry goes in `Figures`, pure, with tests, as in plan 012.

- **Lines:**
  - **Star tiles:** Islamic star-and-rosette straps by Hankin's method. Rays
    from each edge's midpoint of a 4.8.8, 6.6.6 or 3.12.12 tiling meet their
    neighbours. The seed picks the tiling and the contact angle.
    `FiguresTest` checks that every ray ends on another.
  - **Asanoha:** the Japanese hemp-leaf star, hexagons split into kites.
- **Shapes:**
  - **Houndstooth.**
  - **Truchet:** Carlson's multi-scale Truchet tiles on a quadtree, arcs of
    several sizes joining smoothly. Arcs, the existing pattern, keeps its
    single size.
  - **Circuit:** tiles with edge sockets placed row by row, each fitting its
    neighbours, drawn as traces, bends, pads and vias. `FiguresTest` checks
    the edges match.
  - **Soft shapes:** cookie, clover, sunny and burst outlines as polar curves
    r(θ) = R(1 + a·cos nθ), with rounded corners. One large shape at the
    point, or scattered by the seed. The androidx shapes library isn't
    needed.
- **Op art**, a new group:
  - **Bulge:** a grid of squares or dots pushed through a lens round the
    point, so it swells like a sphere (Vasarely).
  - **Chladni:** the nodal lines of a vibrating plate,
    cos(nπx)cos(mπy) − cos(mπx)cos(nπy) = 0. The seed picks n and m. It
    reuses Contours' marching squares at a quarter of the resolution.
  - **Dither:** a Bayer matrix over the background's lightness, in chunky
    ink pixels, for the 1-bit and 8-bit look. It reads the background as Low
    poly and Cells do (`Motif.samples`).

**Fluted glass is a finish, not a pattern** (`Design.flutes`, 0 by default,
so saved recipes still load), beside Grain and Vignette. It works over any
design:

- vertical reeds that each show a squeezed slice of what is under them;
- each reed gets a thin highlight and shadow;
- Rotation doesn't turn it; it is the screen's own direction.

Surprise me and fresh designs add it now and then.

**As built:**

- **The new patterns go last in `Motif`.** A preset's palette follows its
  pattern's place in the list, so inserting them among their groups would
  have recoloured the existing gallery. `Motif.grouped` puts each group
  together for the picker; the gallery already grouped them.
- **What Weight does where a mark has no size:** in Truchet, how often a
  tile splits; in Circuit, how many traces and how heavy; in Soft shapes, how
  close they pack; in Bulge, how much it swells; in Dither, how much is
  inked. Truchet's arcs must stay a third of a tile wide, or the sizes no
  longer join.
- **Chladni doesn't turn:** its lines come from a grid over the screen, as
  Contours' do, and a turned grid would leave the corners bare.
- **Soft shapes:** one seed in four draws the single large shape with echoes.
- **Fluted glass** lightens as well as scales each reed's highlight, so it
  shows over black.

Each new pattern gets four palettes, as before, and a base look tuned on
contact sheets (plan 005's debug hook).

## Rejected

- **Generating at show time without keeping a file:** plan 005's reasons
  still hold. The renderer, the framing editor and the thumbnails would each
  need a second path.
- **Clearing every unstarred design as soon as it leaves the screen:**
  Previous and a late star would find nothing.
- **Like and Dislike buttons:** the star already means "keep this and show
  more like it", and Not this one is the dislike.
- **Partial re-roll** (same colours with a new pattern, or the reverse) as a
  gesture: the designer's Shuffle and pattern picker already do it by hand.
  Worth adding if fresh-design albums are used a lot.
- **Not this one on the widget:** a mis-tap on the home screen would delete a
  photo with no undo in reach.
- **Showing a generating album's starred designs again**, as Shuffle shows
  favourites twice: it would stop being fresh. Star one and add it to an
  ordinary album.
- **Sayagata** (interlocking fret): its unit is a manji, which reads as a
  swastika to many.
- **Near-duplicates of patterns we have:** gingham and tartan (Plaid),
  chevron (Zigzag), Worley noise (Cells), haikei's blob scatter (Blobs,
  Pebbles, Bubbles).
- **Two patterns in one design, masks, and kaleidoscope symmetry:** each
  changes the recipe and the designer more than this plan should. Masks
  come first if designs get another round.

## Order of work

1. Nine patterns and the flutes finish (contact sheets, `FiguresTest`,
   `PresetsTest`).
2. Colours from a photo and harmonies (`Palette`, its tests).
3. Generating albums, taste, `State.tidy` and Not this one (`PlanTest` for
   the newest pick and `Plan.tidy`; the emulator for screen-off with both
   screens generating).
4. Double-tap for next (emulator, then the A35).

Released together as 0.9.0, or as 0.9.0 (1–2) and 0.10.0 (3–4) if the first
part is ready well before the rest.
