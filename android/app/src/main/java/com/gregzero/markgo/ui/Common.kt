package com.gregzero.markgo.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

/** Couleurs proposées pour une carte (`#RRGGBB`). */
val CARD_COLORS = listOf(
    "#D32F2F", "#C2185B", "#7B1FA2", "#303F9F", "#1976D2", "#0097A7",
    "#388E3C", "#AFB42B", "#F57C00", "#5D4037", "#455A64", "#212121",
    // Blanc et gris (0.6.10, demande de Greg).
    "#FFFFFF", "#9E9E9E",
)

fun parseColor(hex: String?): Color? {
    if (hex == null || !Regex("^#[0-9A-Fa-f]{6}$").matches(hex)) return null
    return Color(0xFF000000 or hex.substring(1).toLong(16))
}

@Composable
fun IconRes(@DrawableRes id: Int, contentDescription: String?, tint: Color = Color.Unspecified) {
    if (tint == Color.Unspecified) {
        Icon(painterResource(id), contentDescription)
    } else {
        Icon(painterResource(id), contentDescription, tint = tint)
    }
}

/** Version de l'application (versionName), affichée dans le menu. */
@Composable
fun appVersion(): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
}

/**
 * Champ de recherche compact (0.6.10, demande de Greg : plus petit que les champs de saisie), utilisé sur tous les
 * écrans qui filtrent : loupe, texte, croix pour effacer.
 */
@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = style.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().compactField().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_search), null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = style, color = colors.onSurfaceVariant, maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) {
                    Text(
                        "✕",
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.clickable { onValueChange("") }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        },
    )
}

/** Cadre des champs compacts : contour arrondi, ou pavé plein en Portefeuille (0.7.0), au trait fin en Précision. */
@Composable
private fun Modifier.compactField(): Modifier {
    val colors = MaterialTheme.colorScheme
    return if (wallet) heightIn(min = 46.dp).clip(buttonShape).background(colors.surface).panelBorder()
    else heightIn(min = 40.dp).border(1.dp, colors.outline, RoundedCornerShape(20.dp))
}

/**
 * Liste déroulante d'un choix parmi [options] (valeur, libellé), dans un champ compact (0.6.10). [extra] : une
 * entrée en plus à la fin de la liste (« + Nouveau rayon… »), qui appelle [onExtra].
 */
@Composable
fun <T> Dropdown(
    label: String?,
    selected: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    extra: String? = null,
    onExtra: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    val text = options.firstOrNull { it.first == selected }?.second.orEmpty()
    val arrow = if (expanded) "▴" else "▾"
    Box(modifier) {
        if (compact) {
            val colors = MaterialTheme.colorScheme
            Row(
                Modifier.fillMaxWidth().compactField()
                    .clickable { expanded = true }
                    .padding(start = 14.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                Text(arrow, color = colors.onSurfaceVariant)
            }
        } else {
            OutlinedTextField(
                value = text,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = label?.let { { Text(it) } },
                trailingIcon = { Text(arrow) },
                modifier = Modifier.fillMaxWidth(),
            )
            // Le champ en lecture seule garde les touches : une couche transparente ouvre la liste.
            Box(Modifier.matchParentSize().clickable { expanded = true })
        }
        FramedMenu(expanded = expanded, onDismiss = { expanded = false }) {
            options.forEach { (value, name) ->
                DropdownMenuItem(
                    text = { Text(name, fontWeight = if (value == selected) FontWeight.SemiBold else null) },
                    onClick = { expanded = false; onSelect(value) },
                )
            }
            if (extra != null) {
                DropdownMenuItem(
                    text = { Text(extra, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
                    onClick = { expanded = false; onExtra() },
                )
            }
        }
    }
}

/**
 * Menu déroulant encadré, sur un fond légèrement différent, pour qu'il ne se fonde pas dans l'écran (0.6.12, demande
 * de Greg).
 */
@Composable
fun FramedMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    if (wallet) {
        DialogColors {
            val colors = MaterialTheme.colorScheme
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = onDismiss,
                shape = panelShape,
                border = if (precision) androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant) else null,
                containerColor = if (colors.background.luminance() > 0.5f) colors.surface else colors.background,
                shadowElevation = 12.dp,
                content = content,
            )
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerHighest,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
        content = content,
    )
}

/** Rouge des modifications non enregistrées et de l'annulation, vert de l'enregistrement, et ce qui est écrit dessus. */
@Composable
internal fun alertColor(): Color = if (wallet) MaterialTheme.colorScheme.error else Color(0xFFD32F2F)

@Composable
private fun readyColor(): Color = if (wallet) MaterialTheme.colorScheme.tertiary else Color(0xFF2E7D32)

@Composable
private fun onStateColor(): Color = if (wallet) MaterialTheme.colorScheme.onError else Color.White

/** Dessin posé sur la couleur d'accent des boutons retour. */
@Composable
private fun accentInk(): Color = if (wallet) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.background

/**
 * Bouton retour de chaque écran (0.6.11, demande de Greg) : rond plein à la couleur d'accent du thème, flèche de la
 * couleur du fond, dans la place habituelle d'une icône de la barre du haut.
 */
@Composable
fun BackButton(onBack: () -> Unit, alert: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    BarIconButton(onClick = onBack) {
        // Rouge tant que la fiche a des modifications non enregistrées (0.6.17, demande de Greg).
        Box(
            Modifier.size(if (wallet) 40.dp else 34.dp).background(if (alert) alertColor() else colors.primary, dotShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_back),
                androidx.compose.ui.res.stringResource(R.string.action_back),
                tint = if (alert) onStateColor() else accentInk(),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Barre du haut d'une fiche, affichée ou en modification (0.6.24, demande de Greg) : l'icône et le nom de l'élément à
 * la place du logo MarkGo, sur la même bande légèrement grisée que les onglets. Le retour est en bas ([DetailButtons]).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DetailTopBar(name: String, icon: @Composable () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    val type = MaterialTheme.typography
    BandTopBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                // Un nom long passe sur plusieurs lignes, en plus petit, sans agrandir la barre.
                Text(
                    name,
                    style = if (wallet) type.titleMedium.copy(fontSize = if (name.length <= 14) 18.sp else 16.sp, lineHeight = 20.sp) else if (name.length <= 14) type.titleLarge else if (name.length <= 36) type.titleMedium else type.titleSmall,
                    maxLines = if (name.length <= 36) 2 else 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
            }
        },
        actions = actions,
    )
}

/**
 * Boutons flottants d'une fiche (0.6.24, demande de Greg) : le retour rond en bas à gauche, [center] au milieu de l'écran,
 * [others] ou la disquette ronde ([onSave]) en bas à droite. À placer avec FabPosition.Center.
 * [alert] : modifications non enregistrées, retour rouge et disquette verte (grise tant qu'il n'y a rien à enregistrer). Pendant la saisie au clavier, le retour se cache pour ne pas
 * couvrir les champs, et la disquette, plus petite, passe au-dessus du clavier.
 */
@Composable
fun DetailButtons(
    onBack: () -> Unit,
    alert: Boolean = false,
    onSave: (() -> Unit)? = null,
    center: (@Composable () -> Unit)? = null,
    others: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val ime = androidx.compose.foundation.layout.WindowInsets.ime
    val typing = ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val round = androidx.compose.foundation.shape.CircleShape
    // Le Scaffold tient déjà compte de la barre de navigation du système.
    val aboveKeyboard = if (onSave == null) Modifier else Modifier.windowInsetsPadding(ime.exclude(androidx.compose.foundation.layout.WindowInsets.navigationBars))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = edge).then(aboveKeyboard),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!typing) {
            FloatingActionButton(
                onClick = onBack,
                shape = round,
                containerColor = if (alert) alertColor() else colors.primary,
                contentColor = if (alert) onStateColor() else accentInk(),
            ) {
                Icon(painterResource(R.drawable.ic_back), androidx.compose.ui.res.stringResource(R.string.action_back))
            }
        } else if (center != null) {
            androidx.compose.foundation.layout.Spacer(Modifier.size(56.dp)) // garde le bouton du milieu au centre
        }
        androidx.compose.foundation.layout.Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { center?.invoke() }
        others()
        if (onSave != null) {
            val icon = @Composable { Icon(painterResource(R.drawable.ic_save), androidx.compose.ui.res.stringResource(R.string.save)) }
            val saveColor = if (alert) readyColor() else colors.surfaceContainerHighest
            val saveIcon = if (alert) onStateColor() else colors.onSurfaceVariant
            if (typing) {
                androidx.compose.material3.SmallFloatingActionButton(onSave, shape = if (precision) buttonShape else round, containerColor = saveColor, contentColor = saveIcon, content = icon)
            } else {
                FloatingActionButton(onSave, shape = round, containerColor = saveColor, contentColor = saveIcon, content = icon)
            }
        }
    }
}

/**
 * Logo MarkGo (0.6.11) : le mot en gras dans une carte de fidélité en contour, avec dans la bande du haut un vrai
 * code-barres Code 128 « MarkGo ».
 */
@Composable
fun MarkGoLogo(height: androidx.compose.ui.unit.Dp = 48.dp, modifier: Modifier = Modifier) {
    // 0.6.25 (proposition 2, validée par Greg) : même dessin et mêmes proportions que l'icône de l'appli (240 × 160), en
    // contour couleur d'accent sur fond transparent ; sur le bandeau bleu de Précision aussi (0.7.2, demande de Greg).
    Icon(painterResource(R.drawable.logo_markgo), "MarkGo", modifier.size(height * 1.5f, height), tint = com.gregzero.markgo.ui.theme.LocalLogoColor.current ?: MaterialTheme.colorScheme.primary)
}

/**
 * Avertissement en quittant une fiche modifiée sans l'enregistrer (0.6.16, demande de Greg) : flèche retour et geste
 * retour d'Android demandent « Enregistrer / Quitter sans enregistrer / Annuler » si [dirty]. Renvoie l'action de la
 * flèche retour.
 */
@Composable
fun leaveGuard(dirty: Boolean, onSave: () -> Unit, onLeave: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = dirty) { asking = true }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(androidx.compose.ui.res.stringResource(R.string.unsaved_title)) },
            text = { Text(androidx.compose.ui.res.stringResource(R.string.unsaved_text)) },
            confirmButton = {
                TextButton(onClick = { asking = false; onSave() }) { Text(androidx.compose.ui.res.stringResource(R.string.save)) }
            },
            dismissButton = {
                DialogButtons {
                    TextButton(onClick = { asking = false; onLeave() }) { Text(androidx.compose.ui.res.stringResource(R.string.unsaved_leave)) }
                    TextButton(onClick = { asking = false }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) }
                }
            },
        )
    }
    return { if (dirty) asking = true else onLeave() }
}

/** Deux boutons secondaires d'une petite fenêtre : côte à côte, ou l'un sous l'autre en Portefeuille. */
@Composable
internal fun DialogButtons(content: @Composable () -> Unit) {
    if (wallet) androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) { content() }
    else Row { content() }
}

/**
 * Petite fenêtre de MarkGo : l'AlertDialog de Material (coins arrondis, fond légèrement grisé), entourée d'un contour
 * couleur d'accent (0.6.22, demande de Greg : « pour toutes les fenêtres comme ça »). Tout le module l'utilise à la place
 * de androidx.compose.material3.AlertDialog.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(),
) {
    if (wallet) {
        WalletDialog(onDismissRequest, confirmButton, modifier, dismissButton, icon, title, text, properties)
        return
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.border(1.5.dp, androidx.compose.material3.MaterialTheme.colorScheme.primary, androidx.compose.material3.AlertDialogDefaults.shape),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = properties,
    )
}

/** Accent adouci des contours de champs et de pavés dans les écrans de modification (0.6.25, choix de Greg : « Contours »). */
@Composable
fun softAccent(): Color = if (wallet) MaterialTheme.colorScheme.outline else androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.primary, 0.55f)

/**
 * Champ de saisie de MarkGo : celui de Material, avec le contour en accent adouci et le libellé en accent ; le libellé
 * d'un champ vide reste gris, comme un texte d'aide (0.6.25, demande de Greg). Tout le module l'utilise à la place de
 * androidx.compose.material3.OutlinedTextField.
 */
@Composable
fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
) {
    val colors = MaterialTheme.colorScheme
    if (wallet) {
        // Portefeuille : champ plein, sans contour, le libellé en petit dedans.
        val none = Color.Transparent
        val weight = nameWeight
        val style = textStyle.copy(fontWeight = textStyle.fontWeight?.takeIf { it > weight } ?: weight)
        if (precision) {
            LinedTextField(value, onValueChange, modifier, readOnly, style, label, placeholder, trailingIcon, suffix, supportingText, isError, keyboardOptions, singleLine, minLines)
            return
        }
        androidx.compose.material3.TextField(
            value = value, onValueChange = onValueChange, modifier = modifier, readOnly = readOnly,
            textStyle = style,
            label = label, placeholder = placeholder, trailingIcon = trailingIcon, suffix = suffix, supportingText = supportingText,
            isError = isError, keyboardOptions = keyboardOptions, singleLine = singleLine, minLines = minLines,
            shape = RoundedCornerShape(14.dp),
            colors = androidx.compose.material3.TextFieldDefaults.colors(
                focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface, errorContainerColor = colors.surface,
                focusedIndicatorColor = none, unfocusedIndicatorColor = none, errorIndicatorColor = none,
                focusedLabelColor = colors.onSurfaceVariant, unfocusedLabelColor = colors.onSurfaceVariant,
                focusedTrailingIconColor = colors.onSurface, unfocusedTrailingIconColor = colors.onSurface,
            ),
        )
        return
    }
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        trailingIcon = trailingIcon,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        keyboardOptions = keyboardOptions,
        singleLine = singleLine,
        minLines = minLines,
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = softAccent(),
            unfocusedLabelColor = if (value.isEmpty()) colors.onSurfaceVariant else colors.primary,
            focusedTrailingIconColor = colors.primary,
            unfocusedTrailingIconColor = colors.primary,
        ),
    )
}

/**
 * [OutlinedTextField] en Précision (0.7.1) : pavé au trait fin, souligné à la couleur des boutons. Le champ de Material ne
 * permet pas de changer son cadre : même contenu, avec un cadre dessiné ici.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier, readOnly: Boolean, textStyle: androidx.compose.ui.text.TextStyle, label: @Composable (() -> Unit)?,
    placeholder: @Composable (() -> Unit)?, trailingIcon: @Composable (() -> Unit)?, suffix: @Composable (() -> Unit)?, supportingText: @Composable (() -> Unit)?, isError: Boolean,
    keyboardOptions: KeyboardOptions, singleLine: Boolean, minLines: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val defaults = androidx.compose.material3.TextFieldDefaults
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
    val underline = if (isError) scheme.error else scheme.primary
    BasicTextField(
        value = value, onValueChange = onValueChange, readOnly = readOnly, textStyle = textStyle.copy(color = if (textStyle.color == Color.Unspecified) scheme.onSurface else textStyle.color), cursorBrush = SolidColor(underline),
        keyboardOptions = keyboardOptions, interactionSource = source, singleLine = singleLine, minLines = minLines,
        modifier = modifier.defaultMinSize(defaults.MinWidth, defaults.MinHeight),
        decorationBox = { inner ->
            defaults.DecorationBox(
                value = value, innerTextField = inner, enabled = true, singleLine = singleLine, visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
                interactionSource = source, isError = isError, label = label, placeholder = placeholder, trailingIcon = trailingIcon, suffix = suffix, supportingText = supportingText,
                contentPadding = if (label == null) defaults.contentPaddingWithoutLabel(start = 12.dp, end = 12.dp) else defaults.contentPaddingWithLabel(start = 12.dp, end = 12.dp),
                colors = defaults.colors(
                    focusedLabelColor = scheme.onSurfaceVariant, unfocusedLabelColor = scheme.onSurfaceVariant,
                    focusedTrailingIconColor = scheme.onSurface, unfocusedTrailingIconColor = scheme.onSurface,
                ),
                container = {
                    Box(
                        Modifier.background(scheme.surface, shape).border(1.dp, scheme.outlineVariant, shape).drawWithContent {
                            drawContent()
                            val h = 2.dp.toPx()
                            drawRect(underline, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h), size = androidx.compose.ui.geometry.Size(size.width, h))
                        },
                    )
                },
            )
        },
    )
}

/** Titre d'une partie d'un écran de modification, en accent (0.6.25). */
@Composable
fun SectionTitle(text: String) {
    if (precision) {
        Text(text, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), modifier = Modifier.padding(top = 4.dp))
        return
    }
    if (wallet) {
        GroupHeader(text, start = 0.dp)
        return
    }
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

/** Bouton rempli à l'accent des écrans de modification (0.6.25), avec une petite icône facultative. */
@Composable
fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    if (wallet) {
        // « Open Food Facts » doit tenir sur une ligne dans une demi-largeur de téléphone.
        WalletButton(onClick, modifier, enabled, primary = false, side = 8.dp) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(18.dp))
            Text(text, style = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 13.5.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(18.dp))
        Text(text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Le champ en contour garde 8 dp au-dessus de lui pour son libellé, pas le champ plein du style Portefeuille. */
@Composable
internal fun labelSpace(): androidx.compose.ui.unit.Dp = if (wallet) 0.dp else 8.dp

/** Bouton carré « Scanner » à droite du champ du code-barres, à sa hauteur (0.6.25). */
@Composable
fun ScanFieldButton(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.padding(start = 8.dp, top = labelSpace()).size(56.dp),
        shape = if (wallet) buttonShape else RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (precision) colors.primary else colors.primaryContainer, contentColor = if (precision) colors.onPrimary else colors.onPrimaryContainer,
        ),
    ) { IconRes(R.drawable.ic_scan, androidx.compose.ui.res.stringResource(R.string.scan_action)) }
}

/** Adresse web d'un texte (« https://… », « www.… » ou « site.fr »), ou null si c'est autre chose (adresse postale…). */
fun webLink(text: String?): String? {
    val t = text?.trim().orEmpty()
    return when {
        Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(t) -> t
        Regex("^[\\w-]+(\\.[\\w-]+)*\\.[a-z]{2,}(/\\S*)?$", RegexOption.IGNORE_CASE).matches(t) -> "https://$t"
        else -> null
    }
}
