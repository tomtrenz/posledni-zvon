# Poslední zvon

Původní 3D akční plošinovka pro Android. Přístavní město Slaník se potápí a kurýrka Mira
musí vyšplhat na zvonici a rozeznít poslední zvon dřív, než ji dostihne příliv.

![Mira skáče po nábřeží u zvonice, pod ní zatopené město](docs/screenshot.png)

## Stažení

APK je v [Releases](../../releases/latest). Potřebuje Android 9 nebo novější a 64bitový
procesor ARM. Hra nepoužívá internet a nežádá o přístup k ničemu v telefonu.

Toto je první verze (0.1.0) s jednou úrovní. Obtížnost a hlasitosti se ještě ladí.

## Ovládání

- **Levý palec:** pohyb, páčka se objeví tam, kde se dotkneš.
- **Vpravo:** skok, úder hákem a úhyb. Tažením mimo tlačítka otáčíš kameru.
- **Římsy:** skoč k hraně s korálovou lištou a zatlač páčku ke zdi.
- **Telefon vlevo nahoře:** řez věží s tebou, zvonem a hladinou. Klepnutím se zvětší.

## Jak je to postavené

Kotlin, Jetpack Compose a [Filament](https://github.com/google/filament). Modely, zvuky
i hudba vznikají přímo v kódu, projekt neobsahuje žádné převzaté herní soubory.

| Modul | Obsah |
|---|---|
| `:core` | společná data a rozhraní |
| `:sim` | pravidla hry v čistém Kotlinu, deterministická |
| `:levels` | stavebnice úrovní a první úroveň |
| `:render` | vykreslování ve Filamentu |
| `:audio` | syntéza zvuku a hudby |
| `:ui` | ovládání, HUD a telefon s mapkou |
| `:app` | aktivita a herní smyčka |

Každou úroveň v testech projde bot od startu až ke zvonu. Podrobnosti jsou
v [docs/DESIGN.md](docs/DESIGN.md).

## Sestavení

Potřebuješ JDK 17 nebo novější a Android SDK 37.1.

```bash
./gradlew :app:assembleDebug
```

```bash
./gradlew test
```

Release se podepisuje klíčem ze složky `signing/`, která v repozitáři není. Bez ní vznikne
nepodepsané APK.
