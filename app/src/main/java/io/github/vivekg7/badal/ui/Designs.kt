package io.github.vivekg7.badal.ui

import android.graphics.ImageDecoder
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.vivekg7.badal.Design
import io.github.vivekg7.badal.Fill
import io.github.vivekg7.badal.Harmony
import io.github.vivekg7.badal.Maker
import io.github.vivekg7.badal.Motif
import io.github.vivekg7.badal.Painter
import io.github.vivekg7.badal.Palette
import io.github.vivekg7.badal.Presets
import io.github.vivekg7.badal.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

/** Designs drawn small, by design and width; 32 MB holds about two hundred gallery tiles. */
private val drawn =
    object : LruCache<Pair<Design, Int>, ImageBitmap>(32 * 1024 * 1024) {
        override fun sizeOf(
            key: Pair<Design, Int>,
            value: ImageBitmap,
        ) = value.width * value.height * 4
    }

fun dropDrawn() = drawn.evictAll()

/** A gallery tile's width in pixels; the full-screen viewer shows it while the design draws at full size. */
private const val TILE = 200

/** Two at a time, so a gallery full of tiles doesn't starve the preview being dragged. */
private val painting = Dispatchers.Default.limitedParallelism(2)

/** A design as JSON, for rememberSaveable and for handing between pages. */
val designJson = Json { ignoreUnknownKeys = true }

fun Design.encoded() = designJson.encodeToString(Design.serializer(), this)

fun decodeDesign(s: String) = designJson.decodeFromString(Design.serializer(), s)

private val DesignSaver = Saver<Design, String>(save = { it.encoded() }, restore = { decodeDesign(it) })

/** The screen's height over its width: designs are drawn in its shape. */
@Composable
private fun screenRatio(): Float {
    val app = LocalContext.current.app
    return remember { app.images.screen().let { (w, h) -> h / w.toFloat() } }
}

/** [d] drawn [width] pixels wide, off the main thread; the last one stays until the next is ready. */
@Composable
private fun rememberDrawn(
    d: Design,
    width: Int,
): ImageBitmap? {
    val ratio = screenRatio()
    val bitmap by produceState(drawn.get(d to width), d, width) {
        value = drawn.get(d to width) ?: withContext(painting) {
            gpu(Painter.render(d, width, (width * ratio).roundToInt())).also { drawn.put(d to width, it) }
        }
    }
    return bitmap
}

@Composable
private fun DesignTile(
    d: Design,
    modifier: Modifier = Modifier,
    width: Int = 240,
    square: Boolean = false,
) {
    val bitmap = rememberDrawn(d, width)
    Box(modifier.aspectRatio(if (square) 1f else 1 / screenRatio()).background(MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/**
 * The premade designs, by kind. Tap one to see it full screen and swipe through
 * them all (plan 013), to change it or add it from there; long-press to pick
 * several and add them as they are. A tab of its own (plan 008), with
 * no [onBack]; or opened from an album, adding to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryPage(
    grid: LazyGridState,
    onBack: (() -> Unit)?,
    onOpen: (Design) -> Unit,
    onAdd: (List<Design>) -> Unit,
    onHelp: (() -> Unit)? = null,
) {
    var selected by remember { mutableStateOf(emptyList<Design>()) }
    val all = remember { Presets.groups.flatMap { it.second } }
    var viewing by remember { mutableStateOf<Int?>(null) }
    viewing?.let { start ->
        val app = LocalContext.current.app
        val (sw, sh) = remember { app.images.screen() }
        val close = { viewing = null }
        Viewer(
            all.size,
            start,
            close,
            key = { it },
            load = { withContext(painting) { gpu(Painter.render(all[it], sw, sh)) } },
            thumb = { rememberDrawn(all[it], TILE) },
            actions = { i ->
                TextButton({
                    close()
                    onOpen(all[i])
                }) { Text("Edit", color = Color.White) }
                TextButton({
                    close()
                    onAdd(listOf(all[i]))
                }) { Text("Add to album", color = Color.White) }
            },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selected.isEmpty()) "Make a wallpaper" else "${selected.size} selected") },
                navigationIcon = {
                    when {
                        selected.isNotEmpty() -> IconButton({ selected = emptyList() }) { Icon(Icons.Close, "Clear selection") }
                        onBack != null -> IconButton(onBack) { Icon(Icons.Back, "Back") }
                    }
                },
                actions = {
                    if (selected.isNotEmpty()) {
                        TextButton({
                            onAdd(selected)
                            selected = emptyList()
                        }) { Text("Add ${selected.size}") }
                    } else if (onHelp != null) {
                        IconButton(onHelp) { Icon(Icons.Help, "Help") }
                    }
                },
            )
        },
    ) { pad ->
        val scope = rememberCoroutineScope()
        // Grid index of each section's title: the intro, then per section its title and its designs.
        val starts =
            remember {
                var at = 1
                Presets.groups.map { (title, designs) -> (title to at).also { at += 1 + designs.size } }
            }
        Column(Modifier.padding(pad)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                starts.forEach { (title, at) -> AssistChip({ scope.launch { grid.scrollToItem(at) } }, { Text(title) }) }
            }
            LazyVerticalGrid(
                GridCells.Fixed(4),
                state = grid,
                contentPadding = PaddingValues(8.dp, 0.dp, 8.dp, 32.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(top = 8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ onOpen(Design()) }) { Text("Start blank") }
                            OutlinedButton({ onOpen(Presets.random(Random.nextInt())) }) {
                                Icon(Icons.Dice, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Surprise me")
                            }
                        }
                    }
                }
                for ((title, designs) in Presets.groups) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(0.dp, 16.dp, 0.dp, 4.dp),
                        )
                    }
                    items(designs) { d ->
                        val isSelected = d in selected
                        DesignTile(
                            d,
                            Modifier
                                .clip(MaterialTheme.shapes.small)
                                .then(if (isSelected) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier)
                                .combinedClickable(
                                    onClick = {
                                        when {
                                            selected.isEmpty() -> viewing = all.indexOf(d)
                                            isSelected -> selected = selected - d
                                            else -> selected = selected + d
                                        }
                                    },
                                    onLongClick = { if (!isSelected) selected = selected + d },
                                ),
                            width = TILE,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Where [designs] go when they weren't made from inside an album: pick one, or
 * make a new one. [onDone] says whether they were added.
 */
@Composable
fun AddToAlbum(
    designs: List<Design>,
    state: io.github.vivekg7.badal.State,
    onDone: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val app = context.app
    // Not into a generating album: it shows only its newest, so these would never show.
    val albums = state.albums.filter { it.maker == null }
    var naming by remember { mutableStateOf(albums.isEmpty()) }

    fun into(
        name: String,
        album: suspend () -> Long,
    ) {
        onDone(true)
        app.scope.launch {
            val n = app.library.make(album(), designs)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, if (n == 0) "Nothing added" else "Added to $name", Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (naming) {
        NameDialog("New album", "", onDone = { name -> into(name) { app.library.create(name) } }, onDismiss = { onDone(false) })
    } else {
        AlbumPicker(albums, onPick = { a -> into(a.name) { a.id } }, onDismiss = { onDone(false) }, onNew = { naming = true })
    }
}

/** One design, being changed: a live preview over its settings. [editing]: it replaces a picture already in the album. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignPage(
    start: Design,
    editing: Boolean,
    onBack: () -> Unit,
    onDone: (Design) -> Unit,
) {
    var d by rememberSaveable(stateSaver = DesignSaver) { mutableStateOf(start) }
    val context = LocalContext.current
    val ratio = screenRatio()
    val movable = d.motif.centred || d.fill == Fill.RADIAL || d.fill == Fill.SWEEP
    var viewing by remember { mutableStateOf(false) }
    val photo =
        rememberPhotoColours { back, inks ->
            d = d.copy(colors = back, inks = inks)
        }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing) "Edit wallpaper" else "New wallpaper") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.Back, "Back") } },
                actions = {
                    IconButton({ d = Presets.random(Random.nextInt()) }) { Icon(Icons.Dice, "Surprise me") }
                    IconButton({ export(context) { if (it.images.export(d)) 1 else 0 } }) { Icon(Icons.Download, "Save to gallery") }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button({ onDone(d) }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 8.dp)) {
                    Text(if (editing) "Save" else "Add to album")
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(0.42f).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                val density = LocalDensity.current
                val heightPx = with(density) { maxHeight.toPx() }
                val widthPx = (heightPx / ratio).roundToInt().coerceAtLeast(16)
                val preview by produceState<ImageBitmap?>(null, widthPx) {
                    // Latest only: while a slider moves, a drawing that is already stale is dropped.
                    snapshotFlow { d }.collectLatest { now ->
                        delay(25)
                        value = withContext(Dispatchers.Default) { Painter.render(now, widthPx, (widthPx * ratio).roundToInt()).asImageBitmap() }
                    }
                }
                Box(
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(1 / ratio)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .then(
                            if (movable) {
                                Modifier.pointerInput(Unit) {
                                    fun at(p: Offset) {
                                        d = d.copy(x = (p.x / this.size.width).coerceIn(0f, 1f), y = (p.y / this.size.height).coerceIn(0f, 1f))
                                    }
                                    awaitEachGesture {
                                        val down = awaitFirstDown()
                                        at(down.position)
                                        drag(down.id) {
                                            at(it.position)
                                            it.consume()
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    preview?.let { Image(it, "Preview", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                // Beside the preview, not on it, where a touch moves the point.
                IconButton({ viewing = true }, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp)) {
                    Icon(Icons.Fullscreen, "Preview full screen")
                }
                if (viewing) {
                    val (sw, sh) = remember { context.app.images.screen() }
                    Viewer(
                        1,
                        0,
                        onClose = { viewing = false },
                        key = { it },
                        load = { withContext(painting) { gpu(Painter.render(d, sw, sh)) } },
                        thumb = { preview },
                    )
                }
            }
            Column(Modifier.weight(0.58f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Section("Background") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Fill.entries.forEach { f -> FilterChip(d.fill == f, { d = d.copy(fill = f) }, { Text(f.label) }) }
                    }
                    ColorRow(d.colors, if (d.fill == Fill.SOLID) 1 else 5, { d = d.copy(colors = it) }) {
                        AssistChip(
                            photo,
                            { Text("From a photo") },
                            leadingIcon = { Icon(Icons.Image, null, Modifier.size(18.dp)) },
                        )
                    }
                    if (d.fill == Fill.LINEAR || d.fill == Fill.SWEEP) Setting("Angle", d.angle, 0..359, "°") { d = d.copy(angle = it) }
                    if (d.fill == Fill.MESH) {
                        OutlinedButton({ d = d.copy(seed = Random.nextInt(1, 100_000)) }, Modifier.padding(horizontal = 16.dp)) {
                            Icon(Icons.Shuffle, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Shuffle")
                        }
                    }
                }
                Section("Pattern") {
                    MotifPicker(d) { m ->
                        val b = Presets.base(m)
                        d = d.copy(motif = m, opacity = b.opacity, scale = b.scale, weight = b.weight, turn = b.turn, x = b.x, y = b.y)
                    }
                    if (d.motif != Motif.NONE) {
                        Text(
                            if (d.motif.samples) "Gap colour" else "Pattern colours",
                            Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        ColorRow(d.inks, if (d.motif.samples) 1 else 5, { d = d.copy(inks = it) }) {
                            HarmonyChip(d.colors, d.inks) { d = d.copy(inks = it) }
                        }
                        Setting(if (d.motif.samples) "Shading" else "Opacity", d.opacity, 0..100, "%") { d = d.copy(opacity = it) }
                        Setting("Size", d.scale, 0..100) { d = d.copy(scale = it) }
                        Setting("Weight", d.weight, 0..100) { d = d.copy(weight = it) }
                        if (d.motif.turns) Setting("Rotation", d.turn, 0..180, "°") { d = d.copy(turn = it) }
                        if (d.motif.seeded) {
                            OutlinedButton({ d = d.copy(seed = Random.nextInt(1, 100_000)) }, Modifier.padding(horizontal = 16.dp)) {
                                Icon(Icons.Shuffle, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Shuffle")
                            }
                        }
                    }
                }
                Section("Finish") {
                    Setting("Grain", d.grain, 0..100, "%") { d = d.copy(grain = it) }
                    Setting("Vignette", d.vignette, 0..100, "%") { d = d.copy(vignette = it) }
                    Setting("Fluted glass", d.flutes, 0..100, "%") { d = d.copy(flutes = it) }
                }
            }
        }
    }
}

/** Every pattern, drawn small in the design's own colours. */
@Composable
private fun MotifPicker(
    d: Design,
    onPick: (Motif) -> Unit,
) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Motif.grouped) { m ->
            val sample = Presets.base(m).copy(fill = d.fill, colors = d.colors, angle = d.angle, inks = d.inks, seed = d.seed)
            val chosen = d.motif == m
            Column(Modifier.width(64.dp).clickable { onPick(m) }, horizontalAlignment = Alignment.CenterHorizontally) {
                DesignTile(
                    sample,
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .then(if (chosen) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier),
                    width = 120,
                    square = true,
                )
                Text(
                    m.label,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun Setting(
    label: String,
    value: Int,
    range: IntRange,
    unit: String = "",
    onChange: (Int) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text("$value$unit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value.toFloat(),
            { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.height(36.dp),
        )
    }
}

/**
 * Opens the Photo Picker, which needs no permission, and gives the photo's
 * colours (plan 014): the darkest for the background, the rest for the
 * pattern. Only a 64×64 copy is read, and nothing of it is kept.
 */
@Composable
private fun rememberPhotoColours(onColours: (back: List<Int>, inks: List<Int>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val p =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val small =
                                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { dec, _, _ ->
                                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                    dec.setTargetSize(64, 64)
                                }
                            Palette.of(IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) })
                        }.getOrDefault(emptyList())
                    }
                if (p.isEmpty()) {
                    Toast.makeText(context, "Couldn't read that photo", Toast.LENGTH_SHORT).show()
                } else {
                    // One colour alone gets its own shades for the pattern, so the pattern shows.
                    val back = p.take(if (p.size >= 4) 2 else 1)
                    onColours(back, p.drop(back.size).ifEmpty { Palette.harmony(Harmony.SHADES, p[0], p[0]) })
                }
            }
        }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** Pattern colours in a harmony with the background's (plan 014). */
@Composable
private fun HarmonyChip(
    colors: List<Int>,
    inks: List<Int>,
    onInks: (List<Int>) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip({ open = true }, { Text("Harmony") }, leadingIcon = { Icon(Icons.Palette, null, Modifier.size(18.dp)) })
        DropdownMenu(open, { open = false }) {
            // From the first colour with a hue, background first: a grey has none to turn.
            val base = (colors + inks).firstOrNull { c -> Palette.lab(c).let { hypot(it[1], it[2]) > 0.03 } } ?: colors.first()
            Harmony.entries.forEach { h ->
                DropdownMenuItem({ Text(h.label) }, {
                    onInks(Palette.harmony(h, base, colors.first()))
                    open = false
                })
            }
        }
    }
}

/**
 * The patterns a generating album may draw (plan 014), many at once, each
 * drawn small. None chosen means all of them.
 */
@Composable
fun MotifChooser(
    chosen: Set<Motif>,
    onDone: (Set<Motif>) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf(chosen) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (picked.isEmpty()) "All patterns" else plural(picked.size, "pattern")) },
        text = {
            LazyVerticalGrid(GridCells.Adaptive(76.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Motif.grouped.filter { it != Motif.NONE }) { m ->
                    val on = m in picked
                    Column(Modifier.clickable { picked = if (on) picked - m else picked + m }, horizontalAlignment = Alignment.CenterHorizontally) {
                        DesignTile(
                            Presets.styled(m, Presets.palettes[m.ordinal % Presets.palettes.size]),
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier),
                            width = 120,
                            square = true,
                        )
                        Text(
                            m.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ onDone(picked) }) { Text("Done") } },
        dismissButton = {
            Row {
                if (picked.isNotEmpty()) TextButton({ picked = emptySet() }) { Text("All") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}

/**
 * A generating album's colours (plan 014): any of the premade palettes, or its
 * own, set with the designer's colour rows.
 */
@Composable
fun MakerColours(
    maker: Maker,
    onDone: (Maker) -> Unit,
    onDismiss: () -> Unit,
) {
    var own by remember { mutableStateOf(maker.colors.isNotEmpty()) }
    var colors by remember { mutableStateOf(maker.colors.ifEmpty { Presets.palettes[0].bg }) }
    var inks by remember { mutableStateOf(maker.inks.ifEmpty { Presets.palettes[0].inks }) }
    val photo =
        rememberPhotoColours { back, i ->
            colors = back
            inks = i
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colours") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!own, { own = false }, { Text("Any") })
                    FilterChip(own, { own = true }, { Text("Your own") })
                }
                if (own) {
                    Text("Background", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                    ColorRow(colors, 5, { colors = it }, padding = PaddingValues(vertical = 8.dp)) {
                        AssistChip(photo, { Text("From a photo") }, leadingIcon = { Icon(Icons.Image, null, Modifier.size(18.dp)) })
                    }
                    Text("Pattern", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge)
                    ColorRow(inks, 5, { inks = it }, padding = PaddingValues(vertical = 8.dp)) { HarmonyChip(colors, inks) { inks = it } }
                }
            }
        },
        confirmButton = {
            TextButton({ onDone(if (own) maker.copy(colors = colors, inks = inks) else maker.copy(colors = emptyList(), inks = emptyList())) }) { Text("Done") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/**
 * A row of colour swatches: tap one to change or remove it, + to add one, up
 * to [max]. Only the first [max] show. [more] follows them: ways to fill the row.
 */
@Composable
private fun ColorRow(
    colors: List<Int>,
    max: Int,
    onChange: (List<Int>) -> Unit,
    padding: PaddingValues = PaddingValues(16.dp, 8.dp),
    more: @Composable RowScope.() -> Unit,
) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(padding),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        colors.take(max).forEachIndexed { i, c ->
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { editing = i },
            )
        }
        if (colors.size < max) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { editing = colors.size },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Add, "Add a colour") }
        }
        more()
    }
    editing?.let { i ->
        ColorDialog(
            initial = colors.getOrElse(i) { colors.lastOrNull() ?: Color.White.toArgb() },
            onDone = { c ->
                onChange(if (i < colors.size) colors.toMutableList().also { it[i] = c } else colors + c)
                editing = null
            },
            onRemove =
                if (i < colors.size && colors.size > 1) {
                    {
                        onChange(colors.toMutableList().also { it.removeAt(i) })
                        editing = null
                    }
                } else {
                    null
                },
            onDismiss = { editing = null },
        )
    }
}

/** Hue, saturation and brightness by hand, a hex code, or a swatch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorDialog(
    initial: Int,
    onDone: (Int) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val color = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
    var hex by remember { mutableStateOf(hexOf(initial)) }

    fun set(c: Int) {
        val f = FloatArray(3)
        android.graphics.Color.colorToHSV(c, f)
        hue = f[0]
        sat = f[1]
        value = f[2]
        hex = hexOf(c)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colour") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Saturation across, brightness down, for the chosen hue.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        .pointerInput(Unit) {
                            fun at(p: Offset) {
                                sat = (p.x / size.width).coerceIn(0f, 1f)
                                value = 1 - (p.y / size.height).coerceIn(0f, 1f)
                                hex = hexOf(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
                            }
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                at(down.position)
                                drag(down.id) {
                                    at(it.position)
                                    it.consume()
                                }
                            }
                        },
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val px = with(LocalDensity.current) { maxWidth.toPx() }
                        val py = with(LocalDensity.current) { maxHeight.toPx() }
                        val r = with(LocalDensity.current) { 9.dp.toPx() }
                        Box(
                            Modifier
                                .offset { IntOffset((sat * px - r).roundToInt(), ((1 - value) * py - r).roundToInt()) }
                                .size(18.dp)
                                .border(2.dp, Color.White, CircleShape)
                                .border(3.dp, Color.Black.copy(alpha = 0.3f), CircleShape),
                        )
                    }
                }
                // Hue.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }))
                        .pointerInput(Unit) {
                            fun at(p: Offset) {
                                hue = (p.x / size.width).coerceIn(0f, 1f) * 359.9f
                                hex = hexOf(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
                            }
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                at(down.position)
                                drag(down.id) {
                                    at(it.position)
                                    it.consume()
                                }
                            }
                        },
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val px = with(LocalDensity.current) { maxWidth.toPx() }
                        val r = with(LocalDensity.current) { 14.dp.toPx() }
                        Box(
                            Modifier
                                .offset { IntOffset((hue / 360f * px - r).roundToInt().coerceIn(0, (px - 2 * r).roundToInt()), 0) }
                                .size(28.dp)
                                .border(3.dp, Color.White, CircleShape),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    OutlinedTextField(
                        hex,
                        { t ->
                            hex = t.take(7)
                            parseHex(hex)?.let { c ->
                                val f = FloatArray(3)
                                android.graphics.Color.colorToHSV(c, f)
                                hue = f[0]
                                sat = f[1]
                                value = f[2]
                            }
                        },
                        singleLine = true,
                        label = { Text("Hex") },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Presets.swatches.forEach { c ->
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { set(c) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ onDone(color) }) { Text("Done") } },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onRemove) { Text("Remove") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}

private fun hexOf(c: Int) = "#%06X".format(c and 0xFFFFFF)

private fun parseHex(s: String): Int? {
    val t = s.removePrefix("#")
    if (t.length != 6) return null
    return t.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }
}
