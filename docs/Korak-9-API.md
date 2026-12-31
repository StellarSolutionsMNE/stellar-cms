# Stellar CMS · Korak 9

## Prva provjera na računaru B

Postojeći CMS može ostati pokrenut. Sve u ovom odjeljku koristi privremeni PostgreSQL 18.6 i migracije V1–V3 iz projekta. Maven preuzima testne binarne fajlove pri prvom pokretanju. Potrebni su JDK 21, pristup Maven repozitorijumu pri prvom pokretanju i dozvola za pokretanje programa iz privremenog direktorijuma. Pokreni testove kao običan korisnik. Docker i lozinke postojeće baze nijesu potrebni.

1. Otvori STS workspace `stellar-cms-dev`. Označi projekat iz direktorijuma `backend`, pritisni **F5**, zatim **Alt+F5** i potvrdi **Maven → Update Project**.
2. Pokreni **Run As → Maven build…**. U **Goals** unesi `clean verify`. Provjeri da je radni direktorijum `backend` i da STS koristi JDK 21.
3. Očekuj `BUILD SUCCESS` i 13 uspješnih JUnit testova, bez preskočenih testova. U Test Reportu su `SecurityConfigTest`, `CmsHttpTest` i `ApiDocumentationTest`. Stara varijabla `CMS_TESTS` više nije potrebna.
4. U `src/test/java/me/stellarsolutions/cms` otvori `CmsApiSandbox.java` i izaberi **Run As → Java Application**. Sačekaj da Tomcat prijavi port `18081`. Ovo je posebna testna aplikacija. Nema je u produkcionom JAR-u.
5. Otvori [Swagger UI](http://127.0.0.1:18081/swagger-ui/index.html) na računaru B. Tu su i [OpenAPI JSON](http://127.0.0.1:18081/v3/api-docs) i [OpenAPI YAML](http://127.0.0.1:18081/v3/api-docs.yaml).
6. Kad završiš, zaustavi samo `CmsApiSandbox`. Svako novo pokretanje dobija prazan, zaseban klaster na slobodnom lokalnom portu.

Ako komanda `mvn.cmd` postoji u PowerShellu, iste korake možeš pokrenuti iz korijena repozitorijuma. Posljednja komanda ostaje aktivna do **Ctrl+C**.

```powershell
mvn.cmd -f backend/pom.xml clean verify
mvn.cmd -f backend/pom.xml spring-boot:test-run "-Dspring-boot.run.main-class=me.stellarsolutions.cms.CmsApiSandbox"
```

| Okruženje | Adresa | Kolačić | Baza |
| --- | --- | --- | --- |
| Redovni CMS na B | `127.0.0.1:8081` | `STELLAR_CMS_SESSION` | Postojeća instanca na B, port `55432` |
| Testni CMS na B | `127.0.0.1:18081` | `STELLAR_CMS_TEST` | Privremeni klaster sa zasebnim ulogama |
| JUnit HTTP testovi | `127.0.0.1`, slobodan port | `STELLAR_CMS_TEST` | Privremeni klaster po Spring kontekstu |

Testna aplikacija postavlja obje JDBC adrese prije pokretanja Flywaya i Hikarija. Ako pokretanje privremenog PostgreSQL-a ne uspije, test se prekida. Postavke SSH tunela, A-Start, B-Start, React na `5174` i sadržaj direktorijuma `release` ostaju netaknuti.

## Postman kolekcija

U Postman Desktop na računaru B uvezi [Stellar-CMS-v1.postman_collection.json](../postman/Stellar-CMS-v1.postman_collection.json). Pokreni **Run collection** nad sva četiri foldera redom, uz jednu iteraciju i uključene kolačiće. Izaberi **No environment** i zadrži podrazumijevani `baseUrl`. Počni sa praznim testnim kolačićem ili se prethodno odjavi iz testnog CMS-a u Postmanu.

Kolekcija provjerava adresu `http://127.0.0.1:18081` i zaglavlje `X-Stellar-CMS-Sandbox` prije upisa. Sama generiše dvije adrese na domenu `example.test`, lozinke, identifikatore i testni API ključ. Vrijednosti iz skripti važe tokom jednog prolaza. Ne izvozi istoriju odgovora sa tokenima. Ako prekineš prolaz, ponovo pokreni testnu aplikaciju i kreni od prvog zahtjeva.

Očekuj 65 zahtjeva i 93 uspješne provjere. Očekivani statusi su na kraju naziva zahtjeva. Na primjer, `403` pri pokušaju da urednik izda ključ znači da zaštita radi. Kolekcija obuhvata svih 20 operacija, uključujući pokušaje pristupa tuđem sajtu, rad sa zastarjelom verzijom, povlačenje objave i opoziv ključa.

Ako imaš Newman, pokreni kolekciju iz korijena repozitorijuma u drugom terminalu.

```powershell
newman.cmd run .\postman\Stellar-CMS-v1.postman_collection.json --bail
```

## Ručna provjera kroz Swagger

Za svaki poziv izaberi **Try it out → Execute**. Swagger koristi trenutni server i za svaku izmjenu sam preuzima CSRF token. Ako pozivaš API iz drugog klijenta, prvo pozovi `GET /api/v1/auth/csrf`, zadrži kolačić i šalji vrijednost `token` u zaglavlju čije ime piše u polju `header`. Ponovi ovaj korak poslije prijave i odjave.

1. U grupi **Nalog** izaberi `POST /api/v1/auth/signup`. Unesi testno ime, e-mail, naziv sajta i izmišljenu lozinku dužine 12–128 znakova. Registracija vraća `201`.
2. Za `POST /api/v1/auth/login` popuni polja forme `email` i `password`. Poslije `204` otvori `GET /api/v1/auth/me`. Kopiraj `sites[0].id` za parametar `site`.
3. U grupi **Stranice** kreiraj stranicu sa `slug` vrijednosti `nas-tim`, sadržajem i `publish=true`. Sačuvaj `id` i `version` iz odgovora. Kod svakog PUT zahtjeva koristi posljednju verziju. Kod povlačenja objave i brisanja pošalji je u upitu.
4. Kao vlasnik izdaj privremeni ključ u grupi **API ključevi**. U **Authorize → deliveryKey** unesi samo vrijednost polja `token`. Sačuvaj `id` ključa za njegov opoziv. Polja `session` i `csrf` možeš ostaviti prazna.
5. U **Delivery** pročitaj `GET /api/v1/delivery/pages/nas-tim`. Sačuvaj izmjenu sa `publish=false`. Delivery i dalje treba da vrati prethodnu objavu. Opozovi ključ i potvrdi da vraća `401`. Na kraju pozovi `POST /api/v1/auth/logout`.

| Pravo | OWNER | EDITOR | Bez članstva |
| --- | --- | --- | --- |
| Čita i mijenja radne verzije | Da | Da | 404 |
| Objavljuje i povlači objavu | Da | Da | 404 |
| Briše neobjavljenu stranicu | Da | 403 | 404 |
| Upravlja članovima i ključevima | Da | 403 | 404 |

Tabela se odnosi na prijavljene korisnike sa važećim CSRF tokenom za izmjene. Uloga se određuje po sajtu. Delivery vraća samo objavljeni sadržaj sajta za koji je ključ izdat.

## Dokumentacija uz redovni CMS

Redovni backend podrazumijevano zatvara Swagger i OpenAPI. Ako želiš dokumentaciju za svoju radnu bazu, zaustavi Javu u **B-Start** pomoću **Ctrl+C** i ostavi PostgreSQL pokrenut. U STS-u u konfiguraciji **Stellar-CMS-Local → Environment** postavi `CMS_API_DOCS=true`, uz postojeći `CMS_DB_PORT=55432`. Pokreni izmijenjeni backend iz STS-a. Otvori [Swagger na radnom CMS-u](http://127.0.0.1:8081/swagger-ui/index.html). Na A je adresa dostupna kroz postojeći tunel dok je povezan. Izmjene na `8081` ostaju u radnoj bazi. Za automatske probe koristi `18081` na B.

Kada završiš, ukloni `CMS_API_DOCS` iz te konfiguracije i ponovo pokreni backend. Pristup dokumentaciji tada vraća `403`. Stari `release\stellar-cms.jar` ostaje na prethodnoj verziji dok ga posebno ne zamijeniš novim buildom. Za JAR sa ugrađenim React panelom prvo napravi `frontend/dist`, pa ponovi Maven build.
