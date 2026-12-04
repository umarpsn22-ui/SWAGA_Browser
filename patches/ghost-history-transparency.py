from pathlib import Path
import sys

root = Path(sys.argv[1])
vm = root / "app/src/main/java/app/swaga/browser/BrowserViewModel.kt"
s = vm.read_text(encoding="utf-8")
old = "if (!ghostModeEnabled && !loaded.ghostSession && u != null) {"
new = "if (u != null) {"
if old in s:
    s = s.replace(old, new, 1)
elif new not in s:
    raise SystemExit("Could not find Ghost Mode page-history condition")
vm.write_text(s, encoding="utf-8")

sheets = root / "app/src/main/java/app/swaga/browser/ui/Sheets.kt"
s = sheets.read_text(encoding="utf-8")
old_copy = "Режим призрака открывает отдельную группу приватных вкладок GeckoView. История, cookies и локальное хранилище сайтов не попадают в обычную историю и очищаются при выходе из режима."
new_copy = "Режим призрака использует отдельные приватные вкладки GeckoView: cookies, кэш и данные сайтов изолированы и очищаются после выхода. Посещённые адреса остаются в истории браузера."
if old_copy in s:
    s = s.replace(old_copy, new_copy, 1)
elif new_copy not in s:
    raise SystemExit("Could not find Ghost Mode privacy explanation")
sheets.write_text(s, encoding="utf-8")
print("Ghost sessions keep ephemeral site data isolated while visited URLs remain visible in browser history.")
