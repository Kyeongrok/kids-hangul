"""Rebrickable 공개 데이터(CSV)로 앱에 넣을 세트·부품 목록을 만든다.

    python tools/build_lego_sets.py

https://rebrickable.com/downloads/ 의 파일을 받아 app/src/main/assets/lego_sets.bin(gzip 글)을 새로 쓴다.
이름이 .gz 이면 빌드가 풀어 버려서 .bin 으로 둔다.
API 키는 필요 없다. 새 세트를 반영하려면 다시 돌리고 앱을 새 버전으로 낸다.

파일 형식(줄마다 하나, 칸은 |):
    # 설명
    C|색 번호|RGB|투명이면 1|그 색 부품이 쓰인 수
    P|부품 번호|들어간 세트 수|가장 흔한 색 번호|이름   ← 나온 순서가 부품 번호표의 자리(0부터)
    S|세트 번호|연도|이름|부품자리,색 번호,개수;...
"""
import collections
import csv
import datetime
import gzip
import io
import os
import urllib.request

BASE = "https://cdn.rebrickable.com/media/downloads/"
MIN_YEAR = 1995      # 이보다 오래된 세트는 아이가 구하기 어렵다
MIN_LINES = 3        # 부품 종류가 이보다 적은 것(열쇠고리·자석 등)은 뺀다
MIN_PIECES = 5
# 조립 세트가 아닌 것(문구·책·열쇠고리·부품 묶음·교구·판촉물 등)은 맨 위 테마로 걸러 낸다.
SKIP_THEMES = {
    "Gear", "Books", "Collectible Minifigures", "LEGO Brand Store", "Promotional", "Service Packs",
    "Bulk Bricks", "Legoland Parks", "Power Functions", "Games", "Dimensions", "DOTS", "Clikits",
    "Scala", "Primo", "Educational and Dacta", "Mindstorms", "Value Packs",
}
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "lego_sets.bin")


def read(name):
    with urllib.request.urlopen(BASE + name + ".csv.gz") as response:
        data = response.read()
    return list(csv.DictReader(io.TextIOWrapper(gzip.GzipFile(fileobj=io.BytesIO(data)), encoding="utf-8")))


def clean(text):
    return text.replace("|", "/").replace("\n", " ").strip()


def main():
    themes = {r["id"]: r for r in read("themes")}

    def root(theme_id):
        parent = themes[theme_id]["parent_id"]
        return root(parent) if parent else themes[theme_id]["name"]

    sets = {r["set_num"]: r for r in read("sets") if root(r["theme_id"]) not in SKIP_THEMES}
    first_inventory = {}
    for r in read("inventories"):
        s = r["set_num"]
        if s in sets and (s not in first_inventory or int(r["version"]) < first_inventory[s][1]):
            first_inventory[s] = (r["id"], int(r["version"]))
    set_of_inventory = {inv: s for s, (inv, _) in first_inventory.items()}

    contents = collections.defaultdict(collections.Counter)
    for r in read("inventory_parts"):
        s = set_of_inventory.get(r["inventory_id"])
        if s and r["is_spare"] == "False":
            contents[s][(r["part_num"], int(r["color_id"]))] += int(r["quantity"])

    kept = [
        s for s, parts in contents.items()
        if int(sets[s]["year"]) >= MIN_YEAR and len(parts) >= MIN_LINES and sum(parts.values()) >= MIN_PIECES
    ]
    kept.sort(key=lambda s: (-int(sets[s]["year"]), s))

    part_slot = {}
    set_count = collections.Counter()
    color_use = collections.defaultdict(collections.Counter)
    for s in kept:
        for part, color in contents[s]:
            part_slot.setdefault(part, len(part_slot))
            color_use[part][color] += contents[s][(part, color)]
        for part in {p for p, _ in contents[s]}:
            set_count[part] += 1
    names = {r["part_num"]: clean(r["name"]) for r in read("parts")}

    lines = [f"# Rebrickable (https://rebrickable.com) 데이터, {datetime.date.today()}, 세트 {len(kept)}개"]
    for r in read("colors"):
        if int(r["id"]) >= 0:
            lines.append(f"C|{r['id']}|{r['rgb']}|{1 if r['is_trans'] == 'True' else 0}|{r['num_parts']}")
    for part in part_slot:
        common = color_use[part].most_common(1)[0][0]
        lines.append(f"P|{part}|{set_count[part]}|{common}|{names.get(part, part)}")
    for s in kept:
        body = ";".join(f"{part_slot[p]},{c},{q}" for (p, c), q in contents[s].items())
        lines.append(f"S|{s}|{sets[s]['year']}|{clean(sets[s]['name'])}|{body}")

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with gzip.open(OUT, "wt", encoding="utf-8", compresslevel=9) as out:
        out.write("\n".join(lines) + "\n")
    print(f"sets {len(kept)}, parts {len(part_slot)}, {os.path.getsize(OUT) / 1e6:.1f} MB -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    main()
