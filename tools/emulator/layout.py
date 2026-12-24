"""Helpers for tools/emulator/check.sh: writes Monodot's preferences with a test home, and reads the saved home back."""
import html, json, re, sys

def prefs(acts_file, mode):
    # Monodot keys apps by the full component name; the activity list gives short ones (pkg/.Class).
    acts = []
    for l in open(acts_file):
        l = l.strip()
        if not l: continue
        pkg, cls = l.split("/", 1)
        acts.append(pkg + "/" + (pkg + cls if cls.startswith(".") else cls))
    a = lambda i: acts[i % len(acts)]
    # Like the owner's home: a picture, clock, battery, weather, apps, progress, storage and a row of four apps.
    items = [
        {"id": 1, "widget": "PIXEL", "w": 2, "h": 2, "c": 0, "r": 0},
        {"id": 2, "widget": "DIGITAL_CLOCK", "w": 2, "h": 2, "c": 2, "r": 0},
        {"id": 3, "widget": "BATTERY", "w": 2, "h": 2, "c": 0, "r": 2},
        {"id": 4, "widget": "WEATHER", "w": 2, "h": 1, "c": 2, "r": 2},
        {"id": 5, "app": a(0), "w": 1, "h": 1, "c": 2, "r": 3},
        {"id": 6, "app": a(1), "w": 1, "h": 1, "c": 3, "r": 3},
        {"id": 7, "widget": "PROGRESS", "w": 2, "h": 1, "c": 0, "r": 4},
        {"id": 8, "app": a(2), "w": 1, "h": 1, "c": 2, "r": 4},
        {"id": 9, "app": a(3), "w": 1, "h": 1, "c": 3, "r": 4},
        {"id": 10, "app": a(4), "w": 1, "h": 1, "c": 0, "r": 5},
        {"id": 11, "widget": "STORAGE", "w": 3, "h": 1, "c": 1, "r": 5},
        {"id": 12, "app": a(5), "w": 1, "h": 1, "c": 0, "r": 6},
        {"id": 13, "app": a(6), "w": 1, "h": 1, "c": 1, "r": 6},
        {"id": 14, "app": a(7), "w": 1, "h": 1, "c": 2, "r": 6},
        {"id": 15, "app": a(8), "w": 1, "h": 1, "c": 3, "r": 6},
    ]
    # A second page with a few apps and a folder, so paging is seen too.
    items += [{"id": 20 + i, "app": a(9 + i), "w": 1, "h": 1, "c": i % 4, "r": 8 + i // 4} for i in range(6)]
    items += [{"id": 40, "w": 1, "h": 1, "c": 2, "r": 9, "folder": [a(15), a(16), a(17)]}]
    j = html.escape(json.dumps(items), quote=True)
    home_only = "true" if mode == "homeonly" else "false"
    print(f"""<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="setup_done" value="true" />
    <boolean name="home_only" value="{home_only}" />
    <int name="home_cols" value="4" />
    <string name="home_items">{j}</string>
</map>""")

def items(xml_file):
    t = open(xml_file).read()
    m = re.search(r'<string name="home_items">(.*?)</string>', t, re.S)
    if not m:
        print("NO-LAYOUT"); return
    arr = json.loads(html.unescape(m.group(1)))
    # Positions and sizes only, sorted, so the comparison is about where things are.
    print(",".join(sorted(f"{o.get('id')}:{o.get('app', o.get('widget', 'folder'))}@{o.get('c')}/{o.get('r')}/{o.get('w')}x{o.get('h')}" for o in arr)))

if __name__ == "__main__":
    if sys.argv[1] == "prefs": prefs(sys.argv[2], sys.argv[3])
    else: items(sys.argv[2])
