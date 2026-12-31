"""Dev-only: generate expected predictions with the official fastText (pip: fasttext-predict).
Output: lid/src/test/resources/lid_expected.tsv  (text TAB label:prob TAB ...)."""
import sys, pathlib
import fasttext  # pip install fasttext-predict (prebuilt wheel, predict only)

ROOT = pathlib.Path(__file__).resolve().parent.parent
MODEL = ROOT / "lid/src/main/assets/lid.176.ftz"
OUT = ROOT / "lid/src/test/resources/lid_expected.tsv"

TEXTS = [
    "und", "de", "the", "hello world", "Привет, как дела?", "Guten Morgen",
    "Bonjour le monde", "This is a test sentence for language identification.", "の", "zzqxw",
    "el gato come pescado en la casa", "Der Hund ist im Garten", "გამარჯობა, როგორ ხარ?",
    "नमस्ते, आप कैसे हैं?", "مرحبا كيف حالك", "Вітаю, як справи?", "Ο καιρός είναι ωραίος σήμερα",
    "今日は天気がいいですね", "Xin chào, bạn khỏe không?", "Merhaba, nasılsın?", "Hej, hur mår du idag?",
    "Czy mówisz po polsku?", "Dzień dobry, jak się masz?", "the quick brown fox jumps over the lazy dog",
    "Kuidas läheb?", "Ik hou van jou", "Tôi đi học mỗi ngày", "A", "1234567890",
    "Ich bin müde, und du?", "Ça va très bien, merci!", "Привет\u00a0мир", "ქართული ტექსტი",
    "Ελληνικά", "日本語のテキストです。", "한국어 문장입니다", "Français, Deutsch, Español",
    "Ceci est un texte en français avec beaucoup de mots courants.",
    "Das ist ein deutscher Text mit vielen Wörtern und Sätzen.",
    "Wikipedia is a free online encyclopedia written and maintained by volunteers.",
    "Die Stadt liegt am Ufer des Flusses und hat etwa dreißigtausend Einwohner.",
]

def main():
    m = fasttext.load_model(str(MODEL))
    lines = []
    for t in TEXTS:
        assert "\t" not in t and "\n" not in t
        labels, probs = m.predict(t, k=5)
        cells = [t] + [f"{l[len('__label__'):]}:{p:.8f}" for l, p in zip(labels, probs)]
        lines.append("\t".join(cells))
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("wrote", OUT, len(lines), "cases")

if __name__ == "__main__":
    sys.exit(main())
