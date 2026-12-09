package dev.pixelos.controls.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.pixelos.controls.R
import dev.pixelos.controls.StandaloneLauncherOptions
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderAppearance
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderLayout
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderOpenStyle
import java.util.Locale

@Composable
internal fun LargeFolderOptions(onReloadRequired: () -> Unit) {
    val context = LocalContext.current
    var hideSearch by remember(context) { mutableStateOf(StandaloneLauncherOptions.hideDockSearch(context)) }
    var options by remember(context) { mutableStateOf(StandaloneLauncherOptions.largeFolderAppearance(context)) }
    var openStyle by remember(context) { mutableStateOf(StandaloneLauncherOptions.largeFolderOpenStyle(context)) }
    var layout by remember(context) { mutableStateOf(StandaloneLauncherOptions.largeFolderLayout(context)) }
    var choosingLayout by rememberSaveable { mutableStateOf(false) }
    var choosingColor by rememberSaveable { mutableStateOf(false) }
    var enteringColor by rememberSaveable { mutableStateOf(false) }
    var hex by rememberSaveable { mutableStateOf("") }

    fun save(value: LargeFolderAppearance) {
        options = value
        StandaloneLauncherOptions.saveLargeFolderAppearance(context, value)
    }

    fun saveColor(color: Int) = save(LargeFolderAppearance(color, options.opacity(), options.iconScale(), options.blur()))

    fun saveOpen(radius: Int = openStyle.cornerDp(),
                 iconScale: Int = openStyle.iconScale()) {
        val style = LargeFolderOpenStyle(radius, iconScale, 0)
        StandaloneLauncherOptions.saveLargeFolderOpenStyle(context, style)
        openStyle = style
    }

    val transparent = stringResource(R.string.folder_opacity_transparent)

    GroupTitle(stringResource(R.string.home_screen))
    SettingsGroup {
        SettingRow(
            title = stringResource(R.string.hide_dock_search),
            subtitle = stringResource(R.string.hide_dock_search_description),
            checked = hideSearch,
            onClick = {
                hideSearch = !hideSearch
                StandaloneLauncherOptions.saveHideDockSearch(context, hideSearch)
                onReloadRequired()
            },
            trailing = { Switch(checked = hideSearch, onCheckedChange = null) }
        )
    }
    GroupTitle(stringResource(R.string.folder_preview))
    SettingsGroup {
        SettingRow(
            stringResource(R.string.large_folder_layout_title),
            stringResource(layout.labelRes()),
            onClick = { choosingLayout = true }
        )
        SettingRow(
            stringResource(R.string.folder_background_color),
            if (options.color() == LargeFolderAppearance.THEME_COLOR) {
                stringResource(R.string.folder_color_theme)
            } else {
                hexLabel(options.color())
            },
            onClick = { choosingColor = true },
            trailing = { ColorSwatch(options.color()) }
        )
        SliderRow(
            stringResource(R.string.folder_background_opacity), value = options.opacity(), range = 0..100, unit = "%",
            valueLabel = { if (it == 0) transparent else "$it%" }
        ) { save(LargeFolderAppearance(options.color(), it, options.iconScale(), options.blur())) }
        SliderRow(stringResource(R.string.folder_background_blur), value = options.blur(), range = 0..100, unit = "%") {
            save(LargeFolderAppearance(options.color(), options.opacity(), options.iconScale(), it))
        }
        SliderRow(stringResource(R.string.folder_preview_icon_size), value = options.iconScale(), unit = "%",
            range = LargeFolderAppearance.MIN_ICON_SCALE..LargeFolderAppearance.MAX_ICON_SCALE
        ) { save(LargeFolderAppearance(options.color(), options.opacity(), it, options.blur())) }
        SettingRow(stringResource(R.string.folder_reset_appearance), onClick = { save(LargeFolderAppearance.DEFAULT) })
    }
    GroupTitle(stringResource(R.string.folder_expanded))
    SettingsGroup {
        SliderRow(stringResource(R.string.folder_expanded_corners), value = openStyle.cornerDp(),
            range = 0..40, unit = " dp") { saveOpen(radius = it) }
        SliderRow(stringResource(R.string.folder_expanded_icon_size), value = openStyle.iconScale(),
            range = 60..125, unit = "%") { saveOpen(iconScale = it) }
    }

    if (choosingLayout) {
        AlertDialog(
            onDismissRequest = { choosingLayout = false },
            title = { Text(stringResource(R.string.large_folder_layout_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(R.string.large_folder_layout_description),
                        style = MaterialTheme.typography.bodyMedium)
                    SettingsGroup(Modifier.selectableGroup()) {
                        for (choice in LargeFolderLayout.values()) {
                            val selected = choice == layout
                            SettingRow(
                                title = stringResource(choice.labelRes()),
                                selected = selected,
                                leading = { LayoutPreview(choice, selected) },
                                trailing = { RadioButton(selected = selected, onClick = null) },
                                onClick = {
                                    if (!selected) {
                                        StandaloneLauncherOptions.saveLargeFolderLayout(context, choice)
                                        layout = choice
                                    }
                                    choosingLayout = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingLayout = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (choosingColor) {
        AlertDialog(
            onDismissRequest = { choosingColor = false },
            title = { Text(stringResource(R.string.folder_background_color)) },
            text = {
                Column {
                    for ((title, color) in listOf(
                        R.string.folder_color_theme to LargeFolderAppearance.THEME_COLOR,
                        R.string.folder_color_light to 0xfffafafa.toInt(),
                        R.string.folder_color_dark to 0xff202124.toInt()
                    )) {
                        SettingRow(stringResource(title), onClick = {
                            saveColor(color)
                            choosingColor = false
                        }, leading = { ColorSwatch(color) },
                            trailing = { RadioButton(selected = color == options.color(), onClick = null) })
                    }
                    SettingRow(stringResource(R.string.folder_color_custom),
                        stringResource(R.string.folder_color_custom_description), onClick = {
                        hex = if (options.color() == LargeFolderAppearance.THEME_COLOR) "" else hexLabel(options.color())
                        choosingColor = false
                        enteringColor = true
                    })
                }
            },
            confirmButton = { TextButton(onClick = { choosingColor = false }) { Text(stringResource(R.string.action_close)) } }
        )
    }

    if (enteringColor) {
        val digits = hex.trim().removePrefix("#")
        val rgb = digits.takeIf { it.length == 6 && it.all { digit -> digit.digitToIntOrNull(16) != null } }
            ?.toIntOrNull(16)
        AlertDialog(
            onDismissRequest = { enteringColor = false },
            title = { Text(stringResource(R.string.folder_color_custom_title)) },
            text = {
                OutlinedTextField(
                    value = hex,
                    onValueChange = { hex = it.take(9) },
                    label = { Text(stringResource(R.string.folder_color_rgb)) },
                    placeholder = { Text("#A8C7FA") },
                    singleLine = true,
                    isError = hex.isNotBlank() && rgb == null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
                )
            },
            confirmButton = {
                TextButton(enabled = rgb != null, onClick = {
                    rgb?.let { saveColor(it or 0xff000000.toInt()) }
                    enteringColor = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { enteringColor = false }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
}

private fun LargeFolderLayout.labelRes() = when (this) {
    LargeFolderLayout.DEFAULT -> R.string.large_folder_layout_default
    LargeFolderLayout.COLOROS -> R.string.large_folder_layout_coloros
    LargeFolderLayout.HYPEROS -> R.string.large_folder_layout_hyperos
}

@Composable
private fun LayoutPreview(layout: LargeFolderLayout, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val panelColor = if (selected) colors.primaryContainer else colors.surfaceContainerHighest
    val tileColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Canvas(Modifier.size(36.dp).background(panelColor, RoundedCornerShape(10.dp))) {
        val inset = 5.dp.toPx()
        val gap = 2.dp.toPx()
        val extent = size.width - 2 * inset

        fun tile(x: Float, y: Float, edge: Float) {
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - x - edge else x
            drawRoundRect(tileColor, Offset(left, y), Size(edge, edge), CornerRadius(edge * 0.25f))
        }

        val columns = if (layout == LargeFolderLayout.HYPEROS) 2 else 3
        val pitch = (extent + gap) / columns
        fun gridTile(column: Int, row: Int, span: Int = 1) {
            tile(inset + column * pitch, inset + row * pitch, span * pitch - gap)
        }

        when (layout) {
            LargeFolderLayout.DEFAULT -> {
                for (row in 0..2) for (column in 0..2) gridTile(column, row)
            }
            LargeFolderLayout.COLOROS -> {
                gridTile(0, 0, span = 2)
                for (row in 0..1) gridTile(2, row)
                for (column in 0..2) gridTile(column, 2)
            }
            LargeFolderLayout.HYPEROS -> {
                gridTile(0, 0)
                gridTile(1, 0)
                gridTile(0, 1)
                val groupStart = inset + pitch
                val miniPitch = (pitch - gap / 2f) / 2f
                for (row in 0..1) for (column in 0..1) {
                    tile(groupStart + column * miniPitch, groupStart + row * miniPitch, miniPitch - gap / 2f)
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(color: Int) {
    val fill = if (color == LargeFolderAppearance.THEME_COLOR) MaterialTheme.colorScheme.surfaceContainerHighest else Color(color)
    Box(Modifier.size(23.dp).background(fill, CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
}

private fun hexLabel(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xffffff)
