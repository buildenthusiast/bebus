# BE Bus

Android приложение от **Build Enthusiast** (семейство BE): разписания на влаковете на БДЖ в България,
офлайн търсене на връзки с прекачвания, табло на гара и влак по номер. Без реклами и без проследяване.
Направено така, че междуградските автобуси да се добавят, когато Националната точка за достъп (НТД,
sipbg.gov.bg/bgnap) публикува техните GTFS разписания (по Наредба Н-7, до 01.01.2027).

## Как работи

1. `tools/gtfs2pack.py` превръща GTFS фийд (zip) в компактен пакет `bebus-data.json.gz` (гари, курсове, календари).
   Може да слее няколко фийда (БДЖ + автобусни превозвачи).
2. GitHub Actions (`.github/workflows/data.yml`) всеки ден сваля фийда и качва пакета в изданието
   [`data`](../../releases/tag/data), само ако разписанието е променено.
3. Приложението има вградено разписание (слага се при компилация) и до два пъти на ден проверява за по-ново в изданието `data`.
   Търсенето (Connection Scan Algorithm, `core/Router.kt`) е изцяло на телефона.

Адресът на фийда се сменя с променливата `BDZ_GTFS_URL` (Settings → Secrets and variables → Actions → Variables).
По подразбиране е `https://gtfs.livetransport.eu/gtfs/bdz.zip` (огледало на фийда на БДЖ от НТД, ползвано и от Transitous, CC-BY-4.0).
### Национална точка за достъп (НТД)

Ако в секретите има `NAP_API_KEY` и `NAP_API_SECRET` (ключ и тайна от профила в портала sipbg.gov.bg/bgnap),
`tools/fetch_nap.py` тегли всички активни GTFS набори през Consumption API
(`/api/v1/datasets` → `/datasets/{id}/subsets` → `/download/{subset_id}`, заглавки `X-API-Key` и `X-API-Secret`):
БДЖ плюс междуградските и междуселищните автобуси. Градският транспорт се пропуска; списъкът се настройва в
`tools/nap_feeds.json`. Без ключ или при грешка се ползва огледалото на БДЖ.

## Компилация и издания

Всяко качване в `main` се компилира: APK, AAB за Google Play и `mapping.txt` (R8 е включен: minify + shrinkResources).
Изданията са с таг `android-v1.0.N`.

| Секрет | Стойност |
| --- | --- |
| `KEYSTORE_BASE64` | ключът за качване (`.jks`), кодиран в base64 |
| `KEYSTORE_PASSWORD` | паролата на ключа |
| `KEY_ALIAS` | псевдонимът (по подразбиране `bebus`) |

В Google Play включи Play App Signing: този ключ е ключ за качване. Качвай и `mapping.txt` към всяка версия.

## Проби

```
python3 tools/test_gtfs2pack.py          # конверторът върху измислен фийд
./gradlew testReleaseUnitTest            # търсачката (app/src/test)
```

Политика за поверителност: `docs/index.html` (GitHub Pages: https://buildenthusiast.github.io/bebus/).
