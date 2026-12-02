from pathlib import Path
import sys

root = Path(sys.argv[1])
p = root / "app/src/main/java/app/swaga/browser/ai/SwagaAiSheet.kt"
s = p.read_text()

def replace_once(old, new, label):
    global s
    if old not in s:
        if new in s:
            return
        raise SystemExit("Gemini chat patch cannot find " + label)
    s = s.replace(old, new, 1)

# Use the full available screen instead of a short floating sheet.
replace_once(
    "Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding().imePadding(),",
    "Modifier.fillMaxWidth().fillMaxHeight().navigationBarsPadding().imePadding(),",
    "full-height chat container",
)

# Gemini-inspired reading column: calm background, restrained user bubble, no card around assistant prose.
replace_once(
    ".background(if (user) colors.selected else colors.surfaceHigh)\n                    .padding(horizontal = 14.dp, vertical = 12.dp),",
    ".background(if (user) colors.selected else Color.Transparent)\n                    .padding(horizontal = if (user) 14.dp else 4.dp, vertical = if (user) 11.dp else 5.dp),",
    "assistant message surface",
)

# Keep messages and composer readable on tablets while using the full width on phones.
if "import androidx.compose.ui.unit.Dp" not in s and "import androidx.compose.ui.unit.dp" in s:
    s = s.replace("import androidx.compose.ui.unit.dp", "import androidx.compose.ui.unit.dp\nimport androidx.compose.ui.unit.Dp", 1)
if "import androidx.compose.foundation.layout.widthIn" not in s:
    s = s.replace("import androidx.compose.foundation.layout.width", "import androidx.compose.foundation.layout.width\nimport androidx.compose.foundation.layout.widthIn", 1)

# Message list centered with a comfortable maximum reading width.
replace_once(
    "modifier = Modifier.weight(1f).fillMaxWidth(),\n                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),",
    "modifier = Modifier.weight(1f).fillMaxWidth().widthIn(max = 720.dp).align(Alignment.CenterHorizontally),\n                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 12.dp),",
    "centered reading column",
)

# Composer remains centered and the text field can grow naturally to six lines.
replace_once(
    "Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp)",
    "Modifier.fillMaxWidth().widthIn(max = 720.dp).align(Alignment.CenterHorizontally).padding(horizontal = 18.dp, vertical = 10.dp)",
    "centered composer",
)
replace_once(
    "modifier = Modifier.weight(1f).padding(vertical = 9.dp),\n                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),",
    "modifier = Modifier.weight(1f).padding(vertical = 9.dp),\n                        maxLines = 6,\n                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),",
    "multiline composer",
)

p.write_text(s)
print("Gemini-style chat layout applied: full-height sheet, uncluttered assistant messages, centered 720dp reading column, and multiline composer.")
