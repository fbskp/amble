#!/usr/bin/env python3
"""Builds the Android string resources (English and German) from the iOS String Catalogs.

The iOS app is the source of truth for wording. Run this after changing a text there:
    python3 Android/tools/gen_strings.py
Texts that only exist on Android, or that must say something different there (Health Connect instead of
Apple Health, and so on), are in OVERRIDES and EXTRA below.
"""
import json, re, os, sys
from xml.sax.saxutils import escape

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
CATALOGS = [os.path.join(ROOT, 'Amble/Amble/Localizable.xcstrings'),
            os.path.join(ROOT, 'Amble/AmbleWidgets/Localizable.xcstrings')]
RES = os.path.join(ROOT, 'Android/app/src/main/res')
KT = os.path.join(ROOT, 'Android/app/src/main/java/org/biskup/amble/data/StringIds.kt')

PLURALS = {
    '%lld more minutes': ('more_minutes', ('%d more minute', '%d more minutes')),
    '%lld more walks': ('more_walks', ('%d more walk', '%d more walks')),
    '%lld weeks in a row': ('weeks_in_a_row', ('%d week in a row', '%d weeks in a row')),
}

# English key -> (en, de) when the iOS wording does not fit Android.
OVERRIDES = {
    'Apple Health': ('Health Connect', 'Health Connect'),
    'Use height from Health (%@)': ('Use height from Health Connect (%@)', 'Größe aus Health Connect verwenden (%@)'),
    'Amble is not allowed to write workouts. Enable it in Settings > Health > Data Access.':
        ('Amble is not allowed to write walks to Health Connect. Allow it in Settings > Health Connect.',
         'Amble darf keine Spaziergänge in Health Connect speichern. Erlaube das unter Einstellungen > Health Connect.'),
    'Health data is not available on this device.':
        ('Health Connect is not available on this phone.', 'Health Connect ist auf diesem Handy nicht verfügbar.'),
    'That walk lasted less than %lld seconds, so it was not saved to Health.':
        ('That walk lasted less than %lld seconds, so it was not saved.', 'Dieser Spaziergang dauerte weniger als %lld Sekunden und wurde deshalb nicht gespeichert.'),
    'Next, iOS asks for Apple Health access, then for Bluetooth.':
        ('Next, Android asks for nearby devices (Bluetooth), notifications and Health Connect.',
         'Als Nächstes fragt Android nach Geräten in der Nähe (Bluetooth), Mitteilungen und Health Connect.'),
    'Saves each walk to Apple Health, with distance and estimated steps.':
        ('Keeps every walk, and saves it to Health Connect with distance and estimated steps.',
         'Behält jeden Spaziergang und speichert ihn in Health Connect, mit Strecke und geschätzten Schritten.'),
    'To get a daily reminder, allow notifications for Amble in the iOS Settings.':
        ('To get a daily reminder, allow notifications for Amble in the Android settings.',
         'Erlaube Mitteilungen für Amble in den Android-Einstellungen, um täglich erinnert zu werden.'),
    'No walks found yet. Amble reads the walks it saved to Apple Health. If you have walked before, allow Amble to read workouts in Settings > Health > Data Access & Devices > Amble.':
        ('No walks yet. Walks you finish with Amble show up here. To bring your walks from another phone, use Import in Settings.',
         'Noch keine Spaziergänge. Spaziergänge, die du mit Amble beendest, erscheinen hier. Um Spaziergänge von einem anderen Handy mitzunehmen, nutze „Importieren“ in den Einstellungen.'),
    'You are using a simulated pad. Walks are not saved to Apple Health.':
        ('You are using a simulated pad. Walks are not saved.', 'Du nutzt ein simuliertes Pad. Spaziergänge werden nicht gespeichert.'),
    'The demo uses a simulated pad so you can look around. Demo walks are not saved to Apple Health.':
        ('The demo uses a simulated pad so you can look around. Demo walks are not saved.',
         'Die Demo nutzt ein simuliertes Pad, damit du dich umsehen kannst. Demo-Spaziergänge werden nicht gespeichert.'),
    "Time your walk in Amble and enter the distance from your pad's display afterwards. The walk is saved to Apple Health.":
        ("Time your walk in Amble and enter the distance from your pad's display afterwards.",
         'Miss die Zeit in Amble und gib danach die Strecke von der Anzeige deines Pads ein.'),
    "The report contains the pad's name and capabilities, your iOS version and the app version. Nothing else.":
        ("The report contains the pad's name and capabilities, your Android version and the app version. Nothing else.",
         'Der Bericht enthält nur den Namen und die Fähigkeiten des Pads, deine Android-Version und die App-Version. Sonst nichts.'),
    'Your companion sometimes says something on the Walk screen. The reminder is optional: one short message a day, skipped on days you have already walked. It is scheduled on this phone only.':
        ('Your companion sometimes says something on the Walk screen. The reminder is optional: one short message a day, skipped on days you have already walked. It is scheduled on this phone only.',
         'Dein Begleiter sagt manchmal etwas auf dem Lauf-Bildschirm. Die Erinnerung ist optional: eine kurze Nachricht pro Tag, die entfällt, wenn du schon gelaufen bist. Sie wird nur auf diesem Handy geplant.'),
    'Bluetooth permission denied (Settings > Amble)':
        ('Bluetooth permission denied (Settings > Apps > Amble)', 'Bluetooth-Zugriff verweigert (Einstellungen > Apps > Amble)'),
    'Zzz...': ('Zzz...', 'Zzz...'),
}

# Texts that exist only on Android: key -> (en, de).
EXTRA = {
    'Permission needed': ('Permission needed', 'Berechtigung nötig'),
    'Allow': ('Allow', 'Erlauben'),
    'Open app settings': ('Open app settings', 'App-Einstellungen öffnen'),
    'Allow Bluetooth access so Amble can find and control your pad.':
        ('Allow access to nearby devices so Amble can find and control your pad.',
         'Erlaube den Zugriff auf Geräte in der Nähe, damit Amble dein Pad finden und steuern kann.'),
    'Your data': ('Your data', 'Deine Daten'),
    'Export progress': ('Export progress', 'Fortschritt exportieren'),
    'Import progress': ('Import progress', 'Fortschritt importieren'),
    'Export walks as CSV': ('Export walks as CSV', 'Spaziergänge als CSV exportieren'),
    'Moves your walks, achievements, companions and goals to another phone, also between Android and iPhone. Import adds what is missing and never removes anything. The CSV file has one line per walk, for a spreadsheet.':
        ('Moves your walks, achievements, companions and goals to another phone, also between Android and iPhone. Import adds what is missing and never removes anything. The CSV file has one line per walk, for a spreadsheet.',
         'Überträgt deine Spaziergänge, Erfolge, Begleiter und Ziele auf ein anderes Handy, auch zwischen Android und iPhone. Beim Importieren wird ergänzt, was fehlt; nichts wird entfernt. Die CSV-Datei hat eine Zeile pro Spaziergang, für eine Tabellenkalkulation.'),
    'Export failed': ('Export failed', 'Export fehlgeschlagen'),
    'Import failed': ('Import failed', 'Import fehlgeschlagen'),
    'Imported': ('Imported', 'Importiert'),
    '%d of %d walks in the file were new and have been added.':
        ('%1$d of %2$d walks in the file were new and have been added.', '%1$d von %2$d Spaziergängen in der Datei waren neu und wurden hinzugefügt.'),
    'This is not an Amble export file.': ('This is not an Amble export file.', 'Das ist keine Amble-Exportdatei.'),
    'This file comes from a newer version of Amble. Update the app first.':
        ('This file comes from a newer version of Amble. Update the app first.', 'Diese Datei stammt aus einer neueren Version von Amble. Aktualisiere zuerst die App.'),
    'Health Connect': ('Health Connect', 'Health Connect'),
    'Save walks to Health Connect': ('Save walks to Health Connect', 'Spaziergänge in Health Connect speichern'),
    'Health Connect is allowed. Every walk is saved there too.':
        ('Health Connect is allowed. Every walk is saved there too.', 'Health Connect ist erlaubt. Jeder Spaziergang wird auch dort gespeichert.'),
    'Walks are kept in Amble. Allow Health Connect to save them there as well, so other fitness apps can see them.':
        ('Walks are kept in Amble. Allow Health Connect to save them there as well, so other fitness apps can see them.',
         'Spaziergänge werden in Amble behalten. Erlaube Health Connect, sie auch dort zu speichern, damit andere Fitness-Apps sie sehen.'),
    'Health Connect is not installed on this phone.':
        ('Health Connect is not installed on this phone.', 'Health Connect ist auf diesem Handy nicht installiert.'),
    'Read height from Health Connect': ('Read height from Health Connect', 'Größe aus Health Connect lesen'),
    'Connected to %@': ('Connected to %@', 'Verbunden mit %@'),
    'Walking · %@': ('Walking · %@', 'Unterwegs · %@'),
    'Paused': ('Paused', 'Pausiert'),
    'Walking pad connection': ('Walking pad connection', 'Verbindung zum Walking Pad'),
    'Shown while Amble is connected to your pad, so Android keeps the connection alive during a walk.':
        ('Shown while Amble is connected to your pad, so Android keeps the connection alive during a walk.',
         'Wird angezeigt, solange Amble mit deinem Pad verbunden ist, damit Android die Verbindung während eines Spaziergangs aufrechterhält.'),
    'Manual walk timer': ('Manual walk timer', 'Timer für manuelle Spaziergänge'),
    'Weekly goals widget': ('Weekly goals widget', 'Wochenziele-Widget'),
    'Open Amble': ('Open Amble', 'Amble öffnen'),
    'Allow notifications': ('Allow notifications', 'Mitteilungen erlauben'),
    'Back': ('Back', 'Zurück'),
    'Cancel': ('Cancel', 'Abbrechen'),
    'Delete': ('Delete', 'Löschen'),
    'Share': ('Share', 'Teilen'),
    'Close': ('Close', 'Schließen'),
    'Safety notice': ('Safety notice', 'Sicherheitshinweis'),
    'Choose': ('Choose', 'Auswählen'),
    'Rate': ('Rate', 'Bewerten'),
    'Amble': ('Amble', 'Amble'),
    'No walks yet.': ('No walks yet.', 'Noch keine Spaziergänge.'),
    '%d kcal': ('%d kcal', '%d kcal'),
    '%d min': ('%d min', '%d Min.'),
    'Amble keeps your walks on this phone. Nothing is sent anywhere.':
        ('Amble keeps your walks on this phone. Nothing is sent anywhere.', 'Amble behält deine Spaziergänge auf diesem Handy. Nichts wird irgendwohin gesendet.'),
    'Share this walk as a picture': ('Share this walk as a picture', 'Diesen Spaziergang als Bild teilen'),
    'Allow Bluetooth': ('Allow Bluetooth', 'Bluetooth erlauben'),
    'Turn on Bluetooth': ('Turn on Bluetooth', 'Bluetooth einschalten'),
    'Searching for a pad needs Bluetooth.': ('Searching for a pad needs Bluetooth.', 'Für die Suche nach einem Pad wird Bluetooth benötigt.'),
    'Enter the distance': ('Enter the distance', 'Strecke eingeben'),
    'Walk saved': ('Walk saved', 'Spaziergang gespeichert'),
    'Walk': ('Walk', 'Gehen'),
    'Unknown': ('Unknown', 'Unbekannt'),
    'avg. %@': ('avg. %@', 'Ø %@'),
}

def load():
    out = {}
    for path in CATALOGS:
        d = json.load(open(path))
        for key, v in d['strings'].items():
            if key in out and out[key].get('de'): continue
            loc = (v.get('localizations') or {}).get('de')
            entry = {'de': None, 'plural': None}
            if loc and 'stringUnit' in loc: entry['de'] = loc['stringUnit']['value']
            elif loc and 'variations' in loc:
                p = loc['variations']['plural']
                entry['plural'] = (p['one']['stringUnit']['value'], p['other']['stringUnit']['value'])
            out[key] = entry
    return out

def fmt(s):
    """iOS format specifiers to Android ones; positional when there is more than one. A lone % is escaped."""
    s = s.replace('%%', '\0')
    spec = re.compile(r'%(\d+\$)?(@|lld|u|d|s)')
    n = len(spec.findall(s))
    i = 0
    def sub(m):
        nonlocal i
        i += 1
        conv = 'd' if m.group(2) in ('lld', 'u', 'd') else 's'
        pos = m.group(1) or (f'{i}$' if n > 1 else '')
        return '\1' + pos + conv   # \1 marks a finished specifier
    s = spec.sub(sub, s)
    s = s.replace('%', '%%').replace('\1', '%')
    return s.replace('\0', '%%')

def xml(s):
    s = escape(s).replace('\\', '\\\\').replace('"', '\\"').replace("'", "\\'")
    if s.startswith('@') or s.startswith('?'): s = '\\' + s
    return s.replace('\n', '\\n')

def slug(key, used):
    words = re.sub(r'[^a-z0-9]+', ' ', key.lower()).split()
    base = '_'.join(words[:7])[:44].strip('_') or 'text'
    if base[0].isdigit(): base = 's_' + base
    name, n = base, 2
    while name in used:
        name = f'{base}_{n}'; n += 1
    used.add(name)
    return name

def main():
    src = load()
    en, de, ids, used = {}, {}, {}, set()
    plurals = {}
    keys = []
    for key, entry in src.items():
        if key in ('', '•', 'z', '%lld %%', '%lld', '%@ km/h', '%lld kcal', '~%lld steps') : continue
        if key in PLURALS:
            name, (one, other) = PLURALS[key]
            plurals[key] = (name, one, other, entry['plural'])
            continue
        if key in OVERRIDES:
            if OVERRIDES[key] is None: continue
            e, d = OVERRIDES[key]
        else:
            e, d = key, entry['de'] or key
        keys.append(key); en[key] = e; de[key] = d
    for key, (e, d) in EXTRA.items():
        if key not in en: keys.append(key)
        en[key], de[key] = e, d
    for key in keys: ids[key] = slug(key, used)

    def write(path, texts, plural_idx):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'w') as f:
            f.write('<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by Android/tools/gen_strings.py from the iOS String Catalogs. Do not edit by hand. -->\n<resources>\n')
            for key in keys:
                f.write(f'    <string name="{ids[key]}">{xml(fmt(texts[key]))}</string>\n')
            for key, (name, one, other, de_pl) in plurals.items():
                if plural_idx == 'en': o, t = one, other
                else: o, t = (de_pl or (one, other))
                f.write(f'    <plurals name="{name}">\n        <item quantity="one">{xml(fmt(o))}</item>\n        <item quantity="other">{xml(fmt(t))}</item>\n    </plurals>\n')
            f.write('</resources>\n')
    write(os.path.join(RES, 'values/strings.xml'), en, 'en')
    write(os.path.join(RES, 'values-de/strings.xml'), de, 'de')

    with open(KT, 'w') as f:
        f.write('// Generated by Android/tools/gen_strings.py. Do not edit by hand.\npackage org.biskup.amble.data\n\nimport org.biskup.amble.R\n\n')
        f.write('/** English wording (as in the iOS app) to Android string resources. */\nobject StringIds {\n    val strings: Map<String, Int> = mapOf(\n')
        for key in keys:
            k = key.replace('\\', '\\\\').replace('"', '\\"').replace('$', '\\$')
            f.write(f'        "{k}" to R.string.{ids[key]},\n')
        f.write('    )\n\n    val plurals: Map<String, Int> = mapOf(\n')
        for key, (name, *_rest) in plurals.items():
            f.write(f'        "{key}" to R.plurals.{name},\n')
        f.write('    )\n}\n')
    print(f'{len(keys)} strings, {len(plurals)} plurals')

main()
