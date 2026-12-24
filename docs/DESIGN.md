# Poslední zvon: společné zadání

Původní 3D akční plošinovka na šířku pro Android. Vlastní svět, postavy, úrovně, vzhled
i zvuky. Nepřebírat jména, postavy, scény, mapy, hudbu ani grafiku z jiných her.

## Příběh
Přístavní město Slaník se potápí. Kurýrka Mira musí vyšplhat na zvonici a rozeznít
poslední zvon, aby se lodě v bouři vrátily. Pod ní stoupá příliv.

## Postavy
- **Mira**: krátký petrolejový kabát, hořčicová brašna, měděný drdol, korálová šála,
  v ruce lodní hák.
- **Potápěč** (DIVER, 3 životy): mosazný automat, soudkové tělo, kulatá helma se
  svítícím průzorem, jedna těžká paže s kladivem.
- **Přístavní** (HARBOURMASTER, 8 životů): o polovinu větší, zelená měděnka, řetěz.

## Vzhled
Stylizované čisté tvary, soumrak po bouři. Korálový obzor, petrolejové moře, okrový
kámen, světlé horní plochy. Hrany, kterých se lze chytit, mají korálovou lištu.
Zatopené střechy s rozsvícenými okny v mlze. Lucerny u kontrolních bodů.

## Moduly (závislosti jen směrem dolů)
| Modul | Typ | Závisí na | Obsah |
|---|---|---|---|
| :app | Android | vše | aktivita, herní smyčka, ukládání |
| :ui | Android, Compose | :core | ovládání, HUD, telefon s řezem věže |
| :render | Android, Filament | :core | implementace GameRenderer |
| :audio | Android | :core | implementace GameAudio, syntéza zvuku |
| :sim | JVM | :core | implementace GameSim, testy |
| :levels | JVM | :core | LevelSpec a stavebnice úrovní |
| :core | JVM | nic | data a rozhraní |

Balíčky: `game.lastbell.<modul>`. Rozhraní v :core mění jen koordinátor.

## Pohyb (jednotky m, s)
| Veličina | Hodnota |
|---|---|
| tělo hráče | poloměr 0,35, výška 1,7; `position` je bod mezi chodidly |
| běh | 6,0 |
| gravitace | 22 |
| odraz | 8,6 (výška 1,68, dolet na rovině asi 4,7) |
| tolerance skoku | 0,10 po opuštění hrany, 0,12 před dopadem |
| zachycení římsy | hrana 1,05 až 2,2 nad chodidly, hráč ve vzduchu a čelem ke zdi |
| výlez | 0,45 |
| úhyb | 0,40, nezranitelnost 0,30, vzdálenost 3,2 |
| úder | 0,42, zásah v 0,16, dosah 2,0 |
| životy | 4, po zásahu 1,0 nezranitelnost, kontrolní bod doplní |

Limity úrovní: mezera nejvýš 3,3, výlez nejvýš 2,8, krok bez skoku 0,3.

## Úroveň 1: Zvonice
Kamenná věž 15 x 15 m se středem v počátku, střecha asi 27,6 m. Cesta stoupá spirálou
po plošinách kolem ní. Postupně učí: skok, římsa, praskající prkna, první Potápěč,
pára, kyvadlové kotvy, pohyblivá plošina, vratidla. Na střeše Přístavní a zvon.
Pět kontrolních bodů, deset dopisů mimo hlavní cestu, 4 až 6 minut.

## Příliv
Zrychluje, když je hráč vysoko nad hladinou, zpomaluje, když je blízko. Po oživení
klesne 6 m pod kontrolní bod. Hráč tone, když má chodidla 0,6 m pod hladinou.

## Výkon
60 snímků/s na střední třídě. Nejvýš 150 vykreslení na snímek, jedno stínové světlo.
Za běhu nealokovat ve vykreslování a zvuku. Žádná síť, žádná oprávnění.

## Pravidla pro agenty
Upravuj jen svůj modul. Nespouštěj Gradle ani emulátor, na disku je málo místa;
sestavuje koordinátor. Nic nemaž mimo svůj modul. Nestahuj soubory.
