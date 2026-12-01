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

## Skład zespołu
1. Alina Lasouskaya
2. Tatiana Mikshta

## Wymagania

- JDK 17 lub nowszy.
- Apache Maven.
- Dostęp do internetu przy pierwszym pobieraniu zależności.

## Struktura kodu

Projekt jest wielomodułowym projektem Maven. Kod źródłowy znajduje się w `src/main/java/tcpecho` każdego modułu.

- `common` – wspólny kod: klasa `Message`, odczytywanie i wysyłanie JSON (`JsonConnection`), konfiguracja (`Config`) oraz narzędzie do logowania (`Logs`).
- `api` – API klienta (`MsgApi`) oraz wynik wysyłania wiadomości (`SendResult`). Zależy od `common`.
- `daemon` – serwer współbieżny (`ConcurrentServer`) oraz mechanizm obsługi połączenia klienta (`ClientHandler`). Zależy od `common`.
- `examples` – przykładowy klient (`Client`). Zależy od `api`.

Serwer uruchamia obsługę każdego klienta (`ClientHandler`) w osobnym wątku.

Pliki konfiguracyjne znajdują się w `daemon/config` (demon) oraz `examples/config` (klient).

## Format wiadomości

Wiadomości są obiektami JSON przesyłanymi przez połączenie TCP jedna po drugiej:

```json
{"recipient": "Administrator", "payload": "treść wiadomości"}
```

- `recipient` – adresat wiadomości (wymagany, nie może być pusty).
- `payload` – przesyłane dane (na razie tekst).

Demon na razie działa jak echo: odsyła klientowi kopię każdej odebranej wiadomości.
Wiadomość bez adresata jest ignorowana, a demon zapisuje o tym ostrzeżenie w logu.

Klient w Javie nie operuje na JSON, tylko na obiektach:

```java
try (MsgApi api = new MsgApi(Path.of("examples/config/client.properties"))) {
    api.send(new Message("Administrator", "Cześć!"));
    Message answer = api.receive();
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

Przykładowe pliki:

- `daemon/config/daemon.properties`
- `examples/config/client.properties`

## Logowanie

Demon i klient korzystają z pakietu `java.util.logging`.
Każde zdarzenie to jedna linia z datą i godziną, np.:

```
2026-12-01 13:01:51.104 INFO    Demon wystartował, nasłuchuje na 127.0.0.1:5000
```

Logowane są zarówno zdarzenia pozytywne (start, połączenie, zakończenie pracy), jak i błędy
(np. nieudane połączenie z demonem, wiadomość bez adresata).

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

## Uruchamianie

Polecenia należy wykonywać w katalogu głównym repozytorium.
Poniższe polecenia są przeznaczone dla macOS i Linux. W systemie Windows zamiast `:` w classpath należy użyć `;`.

### Serwer

```bash
java -cp "daemon/target/classes:daemon/target/dependency/*" tcpecho.daemon.ConcurrentServer daemon/config/daemon.properties
```

Aby zakończyć działanie serwera, naciśnij `Ctrl+C`. Demon zapisze wtedy w logu informację o zakończeniu pracy.

### Klient

W osobnym terminalu, w tym samym katalogu, wykonaj:

```bash
java -cp "examples/target/classes:examples/target/dependency/*" tcpecho.example.Client examples/config/client.properties n
```

Zamiast `n` należy podać dodatnią liczbę całkowitą określającą liczbę wiadomości wysyłanych przez jedno połączenie TCP.
Bez podania parametru klient wysyła jedną wiadomość.

Klient wyświetla odpowiedzi serwera i sprawdza zgodność ich danych z wysłanymi wiadomościami
(w kolejnych wiadomościach używane są różne dane `payload`, także ze znakami specjalnymi).
