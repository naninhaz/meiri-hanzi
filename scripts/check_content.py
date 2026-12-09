from collections import Counter
from pathlib import Path
import json
import re
import xml.etree.ElementTree as ET

assets = Path(__file__).resolve().parents[1] / "app/src/main/assets"
cards = []
for line in (assets / "hanzi.txt").read_text().splitlines():
    han, pinyin, answers, compound, example, reading, translation, note = line.split("|")
    assert len(han) == 1 and "\u4e00" <= han <= "\u9fff"
    assert all((pinyin, answers, compound, example, reading, translation, note))
    assert len(compound.split("·")) == 3 and han in compound.split("·")[0]
    assert han in example, han
    assert len(set(answers.split(";"))) == len(answers.split(";"))
    stroke = json.loads((assets / "strokes" / f"{han}.json").read_text())
    assert len(stroke["strokes"]) == len(stroke["medians"]) > 0
    assert all(len(median) >= 2 for median in stroke["medians"])
    cards.append(han)
assert len(set(cards)) == len(cards) >= 100

kind = ""
messages = Counter()
seen = set()
for line in (assets / "humor.txt").read_text().splitlines():
    if re.fullmatch(r"\[\w+\]", line):
        kind = line[1:-1]
    else:
        assert kind and line and line not in seen
        seen.add(line)
        messages[kind] += 1
for kind, minimum in dict(correct=50, wrong=50, encourage=30, idle=30).items():
    assert messages[kind] >= minimum
assert all(messages[f"daily{i}"] >= 5 for i in range(6))

manifest = ET.parse(assets.parent / "AndroidManifest.xml")
android = "{http://schemas.android.com/apk/res/android}"
assert all(el.get(android + "name") != "android.permission.INTERNET" for el in manifest.findall("uses-permission"))
print(f"{len(cards)} fichas com traços e {len(seen)} mensagens verificadas.")
