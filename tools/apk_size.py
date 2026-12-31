#!/usr/bin/env python3
"""Разбивка веса APK по категориям. Запускать на собранном APK (вне песочницы):

    python3 tools/apk_size.py app/build/outputs/apk/release/app-release-unsigned.apk

Показывает размер в APK (сжатый и распакованный) по категориям и самые тяжёлые файлы.
Ничего не собирает и не меняет.
"""
import sys
import zipfile
from collections import defaultdict


def category(name: str) -> str:
    if name.endswith(".dex"):
        return "dex (код)"
    if name.startswith("lib/"):
        parts = name.split("/")
        return f"native {parts[1]}" if len(parts) > 2 else "native"
    if name.startswith("assets/"):
        return "assets (модели lid, ...)"
    if name == "resources.arsc":
        return "resources.arsc (строки, ссылки)"
    if name.startswith("res/"):
        return "res (иконки, темы, layout)"
    if name.startswith("META-INF/"):
        return "META-INF (подписи)"
    return "прочее"


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    path = sys.argv[1]
    totals = defaultdict(lambda: [0, 0, 0])  # сжатый, распакованный, файлов
    entries = []
    with zipfile.ZipFile(path) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            cat = category(info.filename)
            t = totals[cat]
            t[0] += info.compress_size
            t[1] += info.file_size
            t[2] += 1
            entries.append((info.compress_size, info.file_size, info.filename))
    total_c = sum(t[0] for t in totals.values())
    total_u = sum(t[1] for t in totals.values())
    print(f"Файл: {path}  ({__import__('os').path.getsize(path) / 1048576:.2f} МБ на диске)\n")
    print(f"{'категория':36} {'в APK, МБ':>10} {'распаковано, МБ':>16} {'файлов':>7}")
    for cat, (c, u, n) in sorted(totals.items(), key=lambda kv: -kv[1][0]):
        print(f"{cat:36} {c / 1048576:10.2f} {u / 1048576:16.2f} {n:7d}")
    print(f"{'итого':36} {total_c / 1048576:10.2f} {total_u / 1048576:16.2f}")
    print("\nСамые тяжёлые файлы (в APK):")
    for c, u, name in sorted(entries, reverse=True)[:12]:
        print(f"  {c / 1048576:8.2f} МБ  {name}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
