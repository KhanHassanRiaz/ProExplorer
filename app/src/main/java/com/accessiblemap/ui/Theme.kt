package com.accessiblemap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** High-contrast palette: pure black background, saturated bright foregrounds. */
object HC {
    val Bg = Color(0xFF000000)
    val Fg = Color(0xFFFFFFFF)
    val Yellow = Color(0xFFFFD600)
    val Cyan = Color(0xFF00E5FF)
    val Green = Color(0xFF00E676)
    val Magenta = Color(0xFFFF40FF)
    val Orange = Color(0xFFFF9100)
    val Red = Color(0xFFFF1744)
    val Dim = Color(0xFF1C1C1C)
}

@Composable
fun AccessibleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = HC.Yellow, onPrimary = Color.Black,
            secondary = HC.Cyan, onSecondary = Color.Black,
            background = HC.Bg, onBackground = HC.Fg,
            surface = HC.Bg, onSurface = HC.Fg,
        ),
        content = content
    )
}

@Composable
fun Screen(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(HC.Bg)
            .safeDrawingPadding()
    ) {
        Text(
            title,
            color = HC.Yellow,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp)
                .semantics { heading() }
        )
        content()
    }
}

/** Large, high-contrast button. */
@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = HC.Yellow,
    subtitle: String? = null,
    big: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = if (big) 72.dp else 56.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black),
        border = BorderStroke(2.dp, if (color == HC.Fg) HC.Cyan else Color.White),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val marker = when {
                text.contains("live", ignoreCase = true) -> "⌖"
                text.contains("explore", ignoreCase = true) || text.contains("world", ignoreCase = true) -> "◎"
                text.contains("setting", ignoreCase = true) -> "⚙"
                text.contains("city", ignoreCase = true) -> "▦"
                text.contains("countr", ignoreCase = true) -> "▰"
                text.contains("continent", ignoreCase = true) -> "◉"
                else -> "＋"
            }
            Text(marker, fontSize = if (big) 27.sp else 21.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics { })
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(text, fontSize = if (big) 22.sp else 17.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(subtitle, fontSize = 14.sp, lineHeight = 18.sp)
            }
            Text("›", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics { })
        }
    }
}

/** A row of equal-width small buttons. */
@Composable
fun ButtonRow(vararg buttons: Pair<String, () -> Unit>, color: Color = HC.Yellow) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for ((label, action) in buttons) {
            BigButton(label, Modifier.weight(1f), color = color, big = false, onClick = action)
        }
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, label: String, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label, fontSize = 16.sp) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, color = HC.Fg),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = HC.Yellow, unfocusedBorderColor = HC.Fg,
                focusedLabelColor = HC.Yellow, unfocusedLabelColor = HC.Fg, cursorColor = HC.Yellow,
            ),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        BigButton("Search", big = false, onClick = onSearch)
    }
}

/** One readable list row: bold title + detail line, the whole row is one TalkBack item. */
@Composable
fun ListRow(title: String, detail: String? = null, color: Color = HC.Fg, onClick: (() -> Unit)? = null) {
    val base = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 5.dp)
        .border(1.5.dp, if (onClick != null) color else HC.Dim, RoundedCornerShape(14.dp))
    if (onClick != null) {
        Button(
            onClick = onClick,
            modifier = base.heightIn(min = 56.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HC.Bg, contentColor = color),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { RowText(title, detail, color) }
                Text("›", color = color, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clearAndSetSemantics { })
            }
        }
    } else {
        Column(base.padding(12.dp)) { RowText(title, detail, color) }
    }
}

@Composable
private fun RowText(title: String, detail: String?, color: Color) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (!detail.isNullOrBlank()) Text(detail, color = HC.Fg, fontSize = 16.sp)
    }
}

@Composable
fun SectionHeading(text: String) {
    Text(
        text,
        color = HC.Cyan,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, top = 14.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

// ---------------- compact controls (map screens: keep the map as big as possible) ----------------

/** Small but still finger-sized (44dp) high-contrast button. */
@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, color: Color = HC.Yellow, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black),
        border = BorderStroke(2.dp, Color.White),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
fun SmallRow(vararg buttons: Pair<String, () -> Unit>, color: Color = HC.Yellow) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for ((label, action) in buttons) SmallButton(label, Modifier.weight(1f), color = color, onClick = action)
    }
}

/** Slim search bar: 44dp text box + Search button. */
@Composable
fun SlimSearch(value: String, onChange: (String) -> Unit, hint: String, onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, color = HC.Fg),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(HC.Yellow),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .border(2.dp, HC.Fg, RoundedCornerShape(8.dp))
                .semantics { contentDescription = hint },
            decorationBox = { inner ->
                Box(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                    if (value.isEmpty()) Text(hint, color = Color(0xFFBDBDBD), fontSize = 16.sp, maxLines = 1)
                    inner()
                }
            }
        )
        SmallButton("Search", color = HC.Yellow, onClick = onSearch)
    }
}

/** Map screen frame: one slim title line instead of the big heading. */
@Composable
fun MapScreen(title: String, showTitle: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(HC.Bg).then(if (showTitle) Modifier.safeDrawingPadding() else Modifier)) {
        if (showTitle) Text(
            title, color = HC.Yellow, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp).semantics { heading() }
        )
        content()
    }
}
