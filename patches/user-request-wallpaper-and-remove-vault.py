from pathlib import Path
import re, sys

root = Path(sys.argv[1])
java = root / "app/src/main/java/app/swaga/browser"
browser = java / "ui/BrowserApp.kt"
s = browser.read_text()
s = s.replace('    var showPasswords by remember { mutableStateOf(false) }\n', '')
s = s.replace('                onPasswords = { showSettings = false; showPasswords = true },\n', '')
s = s.replace('        if (showPasswords) PasswordVaultSheet(onDismiss = { showPasswords = false })\n', '')
browser.write_text(s)

settings = java / "ui/Sheets.kt"
s = settings.read_text()
s = s.replace('    onPasswords: () -> Unit,\n', '')
s, n = re.subn(r'\s*Group\("Менеджер паролей"\)\s*\{.*?\n\s*\}\n(?=\s*Group\("Приватность"\))', '\n', s, count=1, flags=re.S)
settings.write_text(s)

for rel in ("ui/PasswordVaultSheet.kt", "security/PasswordVault.kt"):
    p = java / rel
    if p.exists():
        p.unlink()

# Add a true thirds grid, 90-degree rotation and preserve rotation in exported crop.
crop = java / "ui/WallpaperCropDialog.kt"
s = crop.read_text()
if "var rotation by remember(uri)" not in s:
    s = s.replace(
        '    var panY by remember(uri) { mutableFloatStateOf(0f) }\n',
        '    var panY by remember(uri) { mutableFloatStateOf(0f) }\n    var rotation by remember(uri) { mutableIntStateOf(0) }\n'
    )
    s = s.replace(
        '                        panY = 0f\n                    }) { Text("Сбросить") }',
        '                        panY = 0f\n                        rotation = 0\n                    }) { Text("Сбросить") }'
    )
    s = s.replace(
        '                                        scaleY = zoom\n',
        '                                        scaleY = zoom\n                                        rotationZ = rotation.toFloat()\n'
    )
    s = s.replace(
        '                                Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.Center).background(Color.White.copy(alpha = 0.42f)))\n                                Box(Modifier.fillMaxHeight().width(1.dp).align(Alignment.Center).background(Color.White.copy(alpha = 0.42f)))',
        '''                                for (i in 1..2) {
                                    Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.TopCenter).offset(y = (previewHeight / 3f) * i).background(Color.White.copy(alpha = 0.55f)))
                                    Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.BottomCenter).offset(y = -(previewHeight / 3f) * i).background(Color.White.copy(alpha = 0.55f)))
                                    Box(Modifier.fillMaxHeight().width(1.dp).align(Alignment.CenterStart).offset(x = (previewWidth / 3f) * i).background(Color.White.copy(alpha = 0.55f)))
                                    Box(Modifier.fillMaxHeight().width(1.dp).align(Alignment.CenterEnd).offset(x = -(previewWidth / 3f) * i).background(Color.White.copy(alpha = 0.55f)))
                                }'''
    )
    s = s.replace(
        '                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {\n                        Row',
        '''                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Поворот", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { rotation = (rotation - 90 + 360) % 360 }) { Text("↶ 90°") }
                        TextButton(onClick = { rotation = (rotation + 90) % 360 }) { Text("↻ 90°") }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row'''
    )
    s = s.replace(
        '                            val src = bitmap ?: return@Button\n',
        '''                            val original = bitmap ?: return@Button
                            val src = if (rotation == 0) original else {
                                val matrix = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
                                Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
                            }
'''
    )
    s = s.replace(
        '                            output.recycle()\n                            onApply(Uri.fromFile(file))',
        '                            output.recycle()\n                            if (src !== original) src.recycle()\n                            onApply(Uri.fromFile(file))'
    )
    s = s.replace(
        'Text("Подсказка: двигай изображение пальцем внутри рамки. Белые линии показывают центр кадра.",',
        'Text("Перемещай фото пальцем, меняй масштаб и поворачивай на 90°. Сетка помогает точно выставить кадр.",'
    )
    s = s.replace('import androidx.compose.foundation.layout.widthIn\n',
                  'import androidx.compose.foundation.layout.widthIn\nimport androidx.compose.foundation.layout.offset\n')
crop.write_text(s)

# The original alpha animation is the source of truth. Never replace it with a generated mascot.
hero = root / "app/src/main/res/raw/swaga_hero_alpha.webp"
start = java / "ui/StartPage.kt"
if not hero.exists():
    raise SystemExit("Original transparent animated hero asset is missing; refusing to substitute another mascot.")
if "R.raw.swaga_hero_alpha" not in start.read_text():
    raise SystemExit("StartPage does not use the original transparent animated hero asset.")

print("Removed password vault; upgraded wallpaper crop controls; verified original transparent animated hero asset.")
