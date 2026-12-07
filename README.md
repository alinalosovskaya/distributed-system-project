# Distributed Messaging Framework
Celem projektu jest stworzenie prototypu rozproszonego systemu przesyłania wiadomości między aplikacjami.

## Planowane funkcje
1. Adresowanie 1–n – nadawca będzie mógł wysłać jedną wiadomość do wielu odbiorców.
2. Architektura peer-to-peer – węzły będą równorzędne i będą samodzielnie obsługiwać komunikację.
3. Transport oparty na IP i transport bez IP – wspólny interfejs pozwoli korzystać z obu rodzajów transportu.
4. Priorytety wiadomości – priorytet będzie wpływał na kolejność wysyłania wiadomości oczekujących w kolejce.
5. Wiadomości o potencjalnie nieograniczonym rozmiarze – dane będą przesyłane w częściach.
6. Niezależność od języka programowania – klienta będzie można napisać w dowolnym języku obsługującym TCP i JSON.

## Planowane technologie
1. Java – implementacja głównej części systemu.
2. TCP – pierwszy transport oparty na IP, z wykorzystaniem klas `ServerSocket` i `Socket`.
3. JSON – format komunikatów wymienianych między klientem a systemem.

## Etapy realizacji
1. Zrealizowano podstawową komunikację między jednym serwerem a jednym klientem. Serwer obsługiwał klientów sekwencyjnie, odczytywał JSON zapisany w jednej linii i odsyłał go do klienta.
2. Dodano serwer współbieżny – każde połączenie klienta jest obsługiwane w osobnym wątku.
3. Zaplanowano komunikację między równorzędnymi węzłami systemu.
4. Dodano parsowanie JSON z użyciem biblioteki Jackson oraz obsługę wieloliniowych komunikatów.
5. Dodano przesyłanie wielu wiadomości przez jedno połączenie TCP. Liczbę wiadomości określa parametr uruchomienia klienta.
6. Dodano sprawdzanie zgodności danych otrzymanej odpowiedzi z wysłanym komunikatem.
7. Dodano API klienta (`MsgApi`) oraz wynik wysyłania zawierający kod statusu i opis błędu.
8. Podzielono kod na moduły Maven: `common`, `api`, `daemon` i `examples`. Usunięto starą, pierwszą wersję `tcp-echo`.
9. Dodano klasę `Message` z polami `recipient` (adresat) i `payload` (dane). Pola są przesyłane w JSON między klientem a demonem, a API klienta nie udostępnia już surowego JSON.
10. Dodano konfigurację z pliku `.properties` (adres IP i numer portu), osobną dla demona i dla klienta. Ścieżka do pliku jest parametrem uruchomienia.
11. Dodano logowanie z użyciem `java.util.logging` – demon i każda instancja API klienta zapisują logi do osobnych plików.
12. Usunięto serwer sekwencyjny – pozostał wyłącznie serwer współbieżny.

## Bieżące zadania z backlogu

| Id | Zrealizowany zakres |
|----|--------------------|
| 12 | Rejestracja statycznego lub dynamicznego adresu klienta, potwierdzenie przez demona, odrzucanie zajętego adresu i wyrejestrowanie po rozłączeniu. |
| 13 | Narzędzie `AddressGenerator` do generowania adresów UUID. |
| 14 | Pole `sender` w klasie `Message`, ustawiane automatycznie przez `MsgApi.send` na adres zarejestrowany przez klienta. |
| 15 | Dostarczenie lokalne: demon nie jest już serwerem echo. Wiadomość trafia do kolejki FIFO adresata, jeśli jest on podłączony do demona; w przeciwnym razie jest usuwana. Nieodebrane wiadomości są usuwane po zakończeniu pracy adresata. |
| 16 | Lista peerów (sąsiednich demonów) w konfiguracji demona. |
| 17 | Pakiet `messaging` oraz nazwa demona `MsgDaemon`. |

## Skład zespołu
1. Alina Lasouskaya
2. Tatiana Mikshta

## Wymagania

- JDK 17 lub nowszy.
- Apache Maven.
- Dostęp do internetu przy pierwszym pobieraniu zależności.

## Struktura kodu

Projekt jest wielomodułowym projektem Maven. Kod źródłowy znajduje się w `src/main/java/messaging` każdego modułu.

- `common` – klasy wspólne: `Message`, żądania i odpowiedzi protokołu (`Request`, `ReceiveResponse`, `RegistrationRequest`, `RegistrationResult`), generator adresów (`AddressGenerator`), odczytywanie i wysyłanie JSON (`JsonConnection`), konfiguracja (`Config`, `Peer`) oraz logowanie (`Logs`).
- `api` – API klienta (`MsgApi`): rejestracja adresu, wysyłanie i odbieranie wiadomości oraz wynik wysyłania (`SendResult`). Zależy od `common`.
- `daemon` – demon współbieżny (`MsgDaemon`), rejestr klientów z kolejkami wiadomości (`ClientRegistry`) oraz obsługa połączenia klienta (`ClientHandler`). Zależy od `common`.
- `examples` – przykładowi klienci: `Client`, `SendClient`, `ReceiveClient` i `RegistrationClient`. Zależą od `api`.

Demon uruchamia obsługę każdego klienta (`ClientHandler`) w osobnym wątku.

Pliki konfiguracyjne znajdują się w `daemon/config` (demon) oraz `examples/config` (klient).

## Protokół połączenia

### Rejestracja klienta

Pierwszym obiektem JSON wysyłanym przez klienta jest prośba o rejestrację:

```json
{"address":"d22e85ca-fce7-4edb-8564-bdd6759f2258"}
```

Demon odpowiada potwierdzeniem:

```json
{"code":"OK","errorMessage":null}
```

Możliwe kody odpowiedzi to `OK`, `INVALID_ADDRESS` i `ADDRESS_IN_USE`.
Adres może należeć tylko do jednego aktywnego klienta danego demona.
Niepusty adres statyczny jest używany dokładnie w postaci podanej przez klienta;
demon nie wymaga formatu UUID. Pusty adres lub zajęty adres powoduje odrzucenie rejestracji i zamknięcie połączenia.

`MsgApi` czeka na potwierdzenie rejestracji przed udostępnieniem połączenia aplikacji.
Odrzucenie rejestracji jest zgłaszane jako `IOException`.
Po wykryciu zamknięcia połączenia demon usuwa wpis z rejestru adresów.

### Wiadomości

Wiadomość jest obiektem JSON:

```json
{"sender": "adres-nadawcy", "recipient": "adres-adresata", "payload": "treść wiadomości"}
```

- `sender` – adres nadawcy; ustawiany automatycznie przez `MsgApi.send` (a następnie przez demona) na adres zarejestrowany przez nadawcę.
- `recipient` – adres adresata (wymagany, nie może być pusty).
- `payload` – przesyłane dane (na razie tekst).

### Żądania klienta po rejestracji

Po udanej rejestracji klient wysyła żądania przez to samo połączenie TCP, jedno po drugim:

```json
{"type":"SEND","message":{"sender":"...","recipient":"adres","payload":"treść"}}
{"type":"RECEIVE","message":null}
```

- `SEND` – demon dodaje wiadomość do kolejki adresata, o ile adresat jest w tym momencie
  podłączony do demona. W przeciwnym razie wiadomość jest usuwana, a demon zapisuje to w logu.
  Demon nie odpowiada na `SEND`. Pole `sender` jest zawsze ustawiane na adres zarejestrowany przez nadawcę.
- `RECEIVE` – demon odpowiada obiektem `{"message": ...}` z najstarszą wiadomością z kolejki klienta
  albo `{"message": null}`, jeśli kolejka jest pusta (demon czeka do jednej sekundy na nową wiadomość).
  `MsgApi.receive` powtarza zapytanie, dopóki nie otrzyma wiadomości.

Kolejka każdego adresata jest kolejką FIFO: za każdym razem `receive` zwraca najstarszą wiadomość.
Gdy klient kończy działanie, jego nieodebrane wiadomości są usuwane, a demon zapisuje to w logu.
Dostarczanie jest na razie wyłącznie lokalne (do klientów podłączonych do tego samego demona).

Klient w Javie nie operuje na JSON, tylko na obiektach:

```java
try (MsgApi api = new MsgApi(Path.of("examples/config/client.properties"))) {
    System.out.println("Adres klienta: " + api.address());

    SendResult result = api.send(Message.to("adres-adresata", "Cześć!"));
    if (!result.isSuccess()) {
        throw new IOException(result.errorMessage());
    }

    Message received = api.receive();
    System.out.println(received.sender() + ": " + received.payload());
}
```

## Adresy klientów

Adres klienta jest identyfikatorem logicznym. Adres IP i port w pliku konfiguracyjnym
określają demona, z którym łączy się API.

Konstruktor `new MsgApi(configFile)` generuje nowy UUID na czas danej sesji.
Konstruktor `new MsgApi(configFile, address)` rejestruje podany adres statyczny,
który można ponownie wykorzystać po zakończeniu poprzedniej sesji.
Oba warianty są dostępne również dla obiektu `Config` zamiast ścieżki do pliku.
Metoda `api.address()` zwraca zarejestrowany adres.

Po kompilacji adres statyczny można przygotować bez uruchamiania demona:

```bash
java -cp common/target/classes messaging.common.AddressGenerator
```

Przykład użycia wcześniej zapisanego adresu:

```java
try (MsgApi api = new MsgApi(
        Path.of("examples/config/client.properties"),
        "d22e85ca-fce7-4edb-8564-bdd6759f2258")) {
    System.out.println(api.address());
}
```

## Konfiguracja

Demon i klient korzystają z osobnych plików konfiguracyjnych (format `.properties`).
Ścieżka do pliku jest podawana jako pierwszy parametr uruchomienia.

| Parametr | Znaczenie | Wymagany |
|----------|-----------|----------|
| `host`   | Demon: adres IP, na którym nasłuchuje (`0.0.0.0` oznacza wszystkie interfejsy). Klient: adres IP demona, z którym się łączy. | tak |
| `port`   | Numer portu (1–65535). | tak |
| `logDir` | Katalog na pliki logów (domyślnie `logs`). | nie |
| `peers`  | Tylko demon: lista sąsiednich demonów (peerów) w formacie `host:port`, oddzielonych przecinkami, np. `127.0.0.1:5001,127.0.0.1:5002`. Na razie demon zapamiętuje i loguje listę, ale nie łączy się z peerami. | nie |

Przykładowe pliki:

- `daemon/config/daemon.properties`
- `examples/config/client.properties`

W plikach `.properties` należy używać wyłącznie znaków ASCII w komentarzach
(plik jest odczytywany jako UTF-8).

## Logowanie

Demon i klient korzystają z pakietu `java.util.logging`.
Każde zdarzenie to jedna linia z datą i godziną, np.:

```
2026-12-01 13:01:51.104 INFO    Demon wystartował, nasłuchuje na 127.0.0.1:5000
```

Logowane są zarówno zdarzenia pozytywne (start, połączenie, zakończenie pracy, dodanie wiadomości do kolejki),
jak i błędy oraz ostrzeżenia (np. nieudane połączenie z demonem, wiadomość bez adresata,
wiadomość usunięta, bo adresat nie jest podłączony, usunięcie nieodebranych wiadomości).

- Demon zapisuje logi do pliku `<logDir>/daemon-<port>.log` (oraz wypisuje je na konsolę).
- Każda instancja API klienta zapisuje logi do osobnego pliku `<logDir>/client-<pid>-<numer>.log`.

Pliki logów są zapisywane w UTF-8. Konsola systemu Windows może wyświetlać polskie znaki jako `?` –
w pliku są one poprawne.

## Kompilacja

Otwórz terminal w katalogu głównym repozytorium (tam, gdzie znajduje się główny plik `pom.xml`) i wykonaj:

```bash
mvn clean package dependency:copy-dependencies
```

Poprawne zakończenie kompilacji jest sygnalizowane komunikatem `BUILD SUCCESS`.
Przed ponowną kompilacją należy zatrzymać uruchomionego demona i klientów (w systemie Windows
uruchomione procesy blokują pliki `.jar`).

## Uruchamianie

Polecenia należy wykonywać w katalogu głównym repozytorium.
Poniższe polecenia są przeznaczone dla macOS i Linux. W systemie Windows zamiast `:` w classpath należy użyć `;`.

### Demon

```bash
java -cp "daemon/target/classes:daemon/target/dependency/*" messaging.daemon.MsgDaemon daemon/config/daemon.properties
```

Aby zakończyć działanie demona, naciśnij `Ctrl+C`. Demon zapisze wtedy w logu informację o zakończeniu pracy.

### Klient wysyłający wiadomości do samego siebie

W osobnym terminalu, w tym samym katalogu, wykonaj:

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.Client examples/config/client.properties n adres
```

Zamiast `n` należy podać dodatnią liczbę całkowitą określającą liczbę wiadomości (domyślnie 1).
Ostatni parametr (`adres`) jest opcjonalny; bez niego klient używa adresu wygenerowanego na czas sesji.
Klient wysyła wiadomości na własny adres, odbiera je z kolejki w demonie i sprawdza ich zgodność
(w kolejnych wiadomościach używane są różne dane `payload`, także ze znakami specjalnymi).

### Wymiana wiadomości między klientami

Terminal 1 (odbiorca o adresie `alice`):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.ReceiveClient examples/config/client.properties alice
```

Terminal 2 (nadawca):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.SendClient examples/config/client.properties alice "Cześć!"
```

W terminalu 1 pojawi się wiadomość wraz z adresem nadawcy. Jeśli adresat nie jest podłączony,
wiadomość jest usuwana, a demon zapisuje ostrzeżenie w logu.

### Rejestracja adresu

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.RegistrationClient examples/config/client.properties adres
```

Klient rejestruje adres (opcjonalny parametr `adres`) i utrzymuje sesję do naciśnięcia Enter.