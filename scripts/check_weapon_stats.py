"""Check the reviewed 26SP5/6 snapshot, optionally replay OCR on local full-size PNGs."""
import argparse
import hashlib
import json
from pathlib import Path

TABLE = Path(__file__).resolve().parents[1] / "downloadPage/public/data/weapons/weapons-v1.json"
DIGESTS = {
    0: "55a730aa17900f00e2476a49a9ed17d2ccd8edf319cc15f607fe42ea18019e90",
    210: "48dc655ad6d69872de82232b4ffea4d89d2b4c5c8dd8e6e4ae65bd7ce3efd23c",
    230: "cb90d4079f898990f29cd5a869c8a6c0066a4f80e96a82b8177c8856c92f6511",
}


def validate_ranking(table):
    rows = table["rows"]
    names = {r["name"] for r in rows}
    bases = [r["name"] for r in rows if r["state"] in ("无", "无/多重射击")]
    if len(bases) != len(names) or set(bases) != names:
        raise ValueError("Missing or duplicate base state")
    ranking = table["ranking"]
    ranges = ranking["ranges"]
    if set(ranges) != {str(m) for r in rows for m in r["meters"]} or not set(ranges.values()) <= {
            "STANDARD", "HIP_FIRE_ONLY", "ADS_AND_SLUGS"}:
        raise ValueError("Missing or unknown distance coverage")
    weapons = ranking["weapons"]
    if not weapons or len(weapons) != ranking["weaponCount"]:
        raise ValueError("Incomplete weapon index")

    def key(name):
        return ''.join(c for c in name.lower() if not c.isspace() and c not in '-_')

    terms = json.loads((TABLE.parents[3] / 'src/i18n/data/glossary.json').read_text(encoding='utf-8'))
    if len({key(name) for name in names}) != len(names):
        raise ValueError('Conflicting row names')
    entities = {key(name): t for t in terms for name in (t['zh'], t['en'], *t.get('aliases', []))}
    keys, targets = set(), set()
    for weapon in weapons:
        zh, en, target = weapon['zh'], weapon['en'], weapon['target']
        for name in (zh, en):
            term = entities.get(key(name))
            if (not key(name) or name.strip() != name or key(name) in keys or
                    term and (term['kind'] != 'weapon' or term['zh'] != zh) or
                    any(key(base) == key(name) and base != target for base in names)):
                raise ValueError(('Conflicting weapon name', name))
            keys.add(key(name))
        if target is not None:
            if target not in names or target in targets:
                raise ValueError(('Invalid ranking target', zh, target))
            targets.add(target)
    if not {t['zh'] for t in terms if t['kind'] == 'weapon'} <= {w['zh'] for w in weapons}:
        raise ValueError('Missing known weapon; use explicit null for unlisted weapons')


def validate(table):
    """Independent consistency checks only. Do not fill missing cells by extrapolation."""
    rows = table["rows"]
    if table["schema"] != 1 or len({(r["name"], r["state"]) for r in rows}) != len(rows) or not rows:
        raise ValueError("Invalid schema, empty table or duplicate key")
    if table["stateCount"] != len(rows) or table["sampleCount"] != sum(len(r["meters"]) for r in rows):
        raise ValueError("Snapshot counts differ from reviewed totals")
    validate_ranking(table)
    for r in rows:
        key = (r["name"], r["state"])
        distances = r["meters"]
        if distances != sorted(set(distances)) or distances[0] != 10:
            raise ValueError(key)
        rpm, ammo = r["rpm"], r["ammo"]
        for distance, damage, dps in zip(distances, r["damage"], r["dps"], strict=True):
            if dps != damage * ammo * rpm // (60 * (ammo - 1)):
                raise ValueError((key, distance, "DPS", dps))
        for hp in ("210", "230"):
            def check(damage, ms, shots=None):
                if damage is None and ms is None and shots is None:
                    return
                count = (int(hp) + damage - 1) // damage
                if ms != round((count - 1) * 60000 / rpm) or (shots is not None and shots != count):
                    raise ValueError((key, hp, damage, ms, shots))
            body, head, bonus = r["btk" + hp]
            for i, (damage, ms) in enumerate(zip(r["damage"], r["ttk" + hp], strict=True)):
                check(damage, ms, body if i == 0 else None)
            check(r["head"], r["head" + hp][0], head)
            check(r["bonus"], r["head" + hp][1], bonus)


def replay(folder, table):
    import cv2
    import numpy as np

    # Calibration is specific to the three sheets. Never reuse the row labels blindly.
    sheets = {}
    for hp, digest in DIGESTS.items():
        raw = (folder / f"{hp}.png").read_bytes()
        if hashlib.sha256(raw).hexdigest() != digest:
            raise ValueError(f"{hp}.png changed. Review headers, row identities and distance bands.")
        image = cv2.imdecode(np.frombuffer(raw, dtype=np.uint8), cv2.IMREAD_COLOR)
        area = image[:, 281:839]
        gray = (area.max(2) < 245) & (area.max(2) - area.min(2) < 6)
        lines = np.where(gray.mean(1) > .85)[0]
        borders = [round(g.mean()) for g in np.split(lines, np.where(np.diff(lines) > 1)[0] + 1)][1:]
        if len(borders) != 99:
            raise ValueError("Unexpected grid")
        sheets[hp] = image, borders

    def cell(hp, i, j):
        image, borders = sheets[hp]
        y = (borders[i] + borders[i + 1]) // 2 - 15
        x = round(279 + j * 112.5)
        crop = image[y+3:y+27, x+3:x+110].astype(float)
        # Suppress red and blue conditional formatting while preserving black digits.
        return np.clip((158 - np.where(crop[:,:,2] > 190, 255, crop[:,:,1])) / 130, 0, 1).astype("float32")

    def centers(hp, j, crop):
        if hp and j in (0, 1, 2, 3, 4, 7, 8):
            return [51, 69, 82, 94]  # seconds to three decimals, read directly as ms
        if not hp and j >= 9:
            return [74, 87, 100]
        width = np.where(crop.max(0) > .42)[0]
        count = round((width[-1] - width[0] + 4) / 12.6)
        return [round(54 + (k - (count - 1) / 2) * 12.6) for k in range(count)]

    refs = []
    for hp, i, j, number in [
        (0,0,0,"24"), (0,0,1,"23"), (0,0,2,"20"), (0,0,3,"19"), (0,0,5,"30"),
        (0,0,6,"695"), (0,1,6,"730"), (0,3,6,"778"), (0,0,9,"287"), (0,3,9,"321"),
        (210,0,0,"0691"), (210,0,1,"0777"), (210,0,2,"0863"), (210,0,4,"0950"),
        (210,0,7,"0432"), (210,0,8,"0345"),
    ]:
        crop = cell(hp, i, j)
        for x, digit in zip(centers(hp, j, crop), number, strict=True):
            refs.append((digit, crop[3:22, x-5:x+6]))

    def read(hp, i, j):
        crop = cell(hp, i, j)
        digits = []
        for x in centers(hp, j, crop):
            _, digit = max((cv2.matchTemplate(crop[:, x-8:x+9], ref, cv2.TM_CCOEFF_NORMED).max(), label)
                           for label, ref in refs)
            digits.append(digit)
        return int("".join(digits))

    # Include mismatches in the report for visual review, never write over the published file.
    differences = []
    checked = 0
    for i, r in zip([i for i in range(97) if i not in (81, 89)], table["rows"], strict=True):
        if r["meters"] != ([10,15,20,25,30] if 82 <= i <= 88 else [10,20,30,40,50]):
            raise ValueError(f"Distance band at {i}")
        groups = {0: r["damage"] + [r["ammo"], r["rpm"]] + r["dps"]}
        for hp in (210, 230):
            suffix = str(hp)
            groups[hp] = r["ttk"+suffix] + [r["head"], r["bonus"]] + r["head"+suffix] + r["btk"+suffix]
        for hp, values in groups.items():
            columns = range(12) if hp else [0,1,2,3,4,5,6,9,10,11,12,13]
            for j, expected in zip(columns, values, strict=True):
                if hp and (i >= 82 or i == 66) and j in (6,8,11):
                    if expected is not None:
                        raise ValueError((hp,i,j,"expected unavailable"))
                    continue
                actual = read(hp, i, j)
                checked += 1
                if actual != expected:
                    differences.append([hp, i, j, actual, expected])
    report = folder / "ocr-review.json"
    report.write_text(json.dumps(differences, indent=2), encoding="utf-8")
    print(f"{checked} numeric cells, {len(differences)} OCR differences vs reviewed data: {report}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--images", type=Path, help="Directory with 0.png, 210.png and 230.png")
    args = parser.parse_args()
    table = json.loads(TABLE.read_text(encoding="utf-8"))
    validate(table)
    print(f"{len(table['rows'])} states verified")
    if args.images:
        replay(args.images, table)
