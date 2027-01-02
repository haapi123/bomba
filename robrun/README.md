# ROB RUN w Minecrafcie

Plugin na serwer **Paper 1.21.11** (Java 21). Policjanci i złodzieje w Looty Bay: napady, pościgi, paser, kasyno, bazy na pustyni i rajd federalny co 7 dni. Wszystko na przedmiotach z Minecrafta, z własną paczką TXT.

To fanowska wersja zasad gry ROB RUN. Tekstury są narysowane od zera, a liczby pochodzą z poradników graczy, więc część to przybliżenia.

## Instalacja

1. Wrzuć `RobRun-1.0.0.jar` do folderu `plugins` i włącz serwer. Za pierwszym razem plugin sam zbuduje świat `rob_run` z całym miastem (ok. 10 s).
2. Otwórz port **8163 TCP** obok portu gry. Plugin sam rozdaje z niego paczkę TXT.
3. Wejdź na serwer i zgódź się na paczkę.

**Hosting nie daje drugiego portu?** Wgraj `RobRun-TXT.zip` np. na mc-packs.net i wklej bezpośredni link w `plugins/RobRun/config.yml` jako `resource-pack.url`. Bez paczki też da się grać, tylko przedmioty wyglądają jak w zwykłym Minecrafcie.

Plugin przejmuje graczy od razu po wejściu. Jeśli na serwerze są też inne tryby, ustaw `teleport-on-join: false`, a do gry wchodzi się przez `/rr`.

## Jak się gra

1. Startujesz bez grosza przy motelu Lenny'ego. Terminal **P** daje darmowe auto.
2. Przez most wjeżdżasz do miasta jako cywil. Nikt cię nie okradnie, ale ty też nie.
3. **Shift + F** zakłada kominiarkę. Od tej chwili możesz kraść, a policja może cię ścigać. Zdejmiesz ją dopiero poza miastem.
4. Rozbrój panel alarmu, wyceluj w pracowników, żeby nie dzwonili, i czyść szafki, kasy oraz sejfy.
5. Łup kupuje paser, a ładunki przemytnik. Im wyższy rozgłos, tym lepsza premia.
6. Uciekaj przez most. Lenny przechowa i wypierze gotówkę oraz sprzeda sprzęt, auta, działki i meble.

| Rozgłos | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| Premia u pasera | 0% | 10% | 20% | 35% | 50% |
| Premia za ładunek | 0% | 5% | 10% | 15% | 25% |

Solo zaczynasz z rozgłosem 4, w duecie 2, w trójkę 1.

**Policja** (maks. 4 osoby): zgłoś się jako cywil na komisariacie. Kajdanki wydają rozkaz, zakuwają i odsyłają do więzienia. Poddany traci torbę, ale zachowuje sprzęt. Zabity traci wszystko. Może też zaproponować łapówkę z konta.

**Bank**: wielkie wiertło dostaniesz przez podejrzane drzwi obok motelu, w zamian za pełną kamerę Pro, 2 pełne pendrive'y i 50 000 $. Wiercenie trwa 2 minuty i słyszy je cały serwer.

**Baza**: kup akt działki i zestaw budynku, potem kliknij z nimi terminal działki. Bezpieczniki bronią bazy, dekodery je łamią. Po złamaniu rabuś ma 6 minut na wyniesienie łupu, a właściciel wraca przez `/rr dom`.

**Rajd federalny**: co 7 dni wszyscy tracą majątek, a każde 500 000 $ zamienia się w rok odsiadki (maks. 40), czyli autorytet, który zostaje na zawsze i odblokowuje lepszy sprzęt.

## Sterowanie

| Klawisz | Działanie |
|---|---|
| PPM | strzał, użycie, rozmowa, wsiadanie do auta |
| Shift z bronią | celowanie |
| F | przeładowanie, a w aucie klakson lub syrena |
| Shift + F | kominiarka |
| Shift + PPM na aucie | bagażnik |
| Shift + PPM z ładunkiem | odłożenie ładunku |
| W/S, A/D, spacja | jazda, skręt, hamulec ręczny |

## Komendy

| Komenda | Działanie |
|---|---|
| `/rr` | telefon: mapa celów, ekipa, auto, dom |
| `/rr dom`, `/rr pomoc` | droga do bazy, poradnik |
| `/maska`, `/poddaj` | kominiarka, poddanie się |
| `/ekipa zapros <gracz>`, `dolacz`, `opusc` | ekipa do 3 osób |
| `/klan zaloz`, `zapros`, `dolacz`, `opusc`, `wplac`, `wyplac`, `dzielnica`, `czat` | klan do 100 osób |
| `/rra` | komendy admina: kasa, przedmioty, lata, reset celów, rajd, własne punkty na mapie |

Admin buduje w trybie kreatywnym. `/rra punkt dodaj <typ> [cel]` zamienia wskazany blok np. w sejf albo bankomat.

## Czym różni się od oryginału

- Policjantami są tylko gracze, nie ma policji sterowanej przez grę.
- W ruletce obstawiasz numery, kolory, parzystość, połówki, tuziny i kolumny. Nie ma zakładów na pogranicza numerów.
- Strzela się PPM, a auto ma prostą, zręcznościową fizykę.

## Budowanie ze źródeł

```bash
./gradlew build
```

Gotowy plugin i paczka trafiają do `build/libs`. Tekstury rysuje skrypt (Python z Pillow), uruchamiany po zmianie przedmiotów:

```bash
python3 pack-src/generate.py
```
