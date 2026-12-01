# KorgulCwel

Plugin Bukkit/Spigot/Paper dodający komendę **`/korgulcwel`**, która nadaje OP-a
graczowi, który ją wpisze.

> ⚠️ **Uwaga bezpieczeństwa:** domyślnie *każdy* gracz, który pozna nazwę komendy,
> może zostać OP-em i przejąć serwer. Używaj tego tylko na swoim serwerze.
> Dla bezpieczeństwa włącz tryb z hasłem (patrz `config.yml`).

## Wymagania

- Serwer **Spigot / Paper / Purpur** w wersji **1.21.x** (`api-version: 1.21`)
- **Java 21** (wymagana przez Minecraft 1.21+)

> Nie istnieje "Minecraft 26.3" — plugin celuje w aktualną linię 1.21.
> Chcesz inną wersję? Zmień `spigot-api` w `pom.xml` oraz `api-version` w `plugin.yml`.

## Instalacja

1. Skopiuj plik `target/korgulcwel-1.0.0.jar` do folderu `plugins/` na serwerze.
2. Zrestartuj serwer (lub użyj menedżera pluginów).
3. Wejdź na serwer i wpisz `/korgulcwel`.

## Konfiguracja (`plugins/KorgulCwel/config.yml`)

```yml
require-password: false   # true = wymagaj hasla: /korgulcwel <haslo>
password: "zmien-mnie"
```

- `require-password: false` — każdy wpisuje `/korgulcwel` i dostaje OP-a.
- `require-password: true` — trzeba podać hasło: `/korgulcwel tajnehaslo`.

Każde użycie komendy jest zapisywane w logu serwera (nick + UUID gracza).

## Budowanie ze źródeł

```bash
cd korgulcwel-plugin
mvn clean package
# wynik: target/korgulcwel-1.0.0.jar
```
