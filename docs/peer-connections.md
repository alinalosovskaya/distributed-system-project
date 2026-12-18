# Podłączenie transportu z zadania 24

Zadanie 23 i logika zadania 25 udostępniają gotowy routing oraz kolejki.
Nie należy zastępować ich drugim buforem ani ponownie implementować decyzji routingu.

## Konfiguracja

- `DaemonConfig.connection()` zawiera host, port klientów oraz katalog logów.
- `domain()` to własna domena; domena należy do jednego demona.
- `peerPort()` jest przeznaczony dla drugiego `ServerSocket`, obsługującego demony.
- `routes()` mapuje obcą domenę na endpoint następnego peera.
- `router.outboxes()` zawiera jedną kolejkę dla każdego unikalnego endpointu z tablicy.

Nie należy tworzyć osobnych połączeń dla domen wskazujących ten sam endpoint.
Przykładowe konfiguracje mają zgodne trasy w obu kierunkach.
Przy wychodzącym i przychodzącym połączeniu trzeba uzgodnić tożsamość tego samego peera,
tak aby do obsługi jego kolejki przypisać tylko jedno aktywne połączenie.

## Wysyłanie

Po zestawieniu połączenia jego wątek wysyłania korzysta z istniejącej kolejki:

```java
while (!Thread.currentThread().isInterrupted()) {
    outbox.forwardNext(message -> connection.send(ProtocolPacket.message(message)));
}
```

`forwardNext` czeka na wiadomość, zapisuje ją przez przekazanego nadawcę i wraca po udanym zapisie.
Nieudany zapis przywraca wiadomość na początek kolejki i zgłasza wyjątek.
Nie wolno przechwytywać i ukrywać błędu wewnątrz przekazanej funkcji `send`.
Po błędzie menedżer połączeń zamyka socket i ponawia connect okresowo.
Przy wymianie połączenia trzeba zamknąć stare, przerwać jego wątki i poczekać na ich koniec,
zanim nowe przejmie wysyłanie. Przerwanie budzi oczekiwanie na pustą kolejkę;
zamknięcie socketa budzi blokujący zapis lub odczyt TCP.

Nowe wiadomości stale trafiają na koniec tej samej kolejki. Nie ma osobnej operacji
„opróżnij bufor po reconnect”, która mogłaby ścigać się z dodawaniem nowych wiadomości.
Potwierdzenie zapisu TCP nie oznacza potwierdzenia odbioru przez aplikację;
bez dodatkowych potwierdzeń ponowienie po zerwaniu połączenia może spowodować duplikat.

## Odbieranie

Wątek odczytu peera przekazuje odebrane wiadomości do:

```java
router.route(packet.message());
```

Nie rejestruje peera jako klienta i nie zastępuje `message.sender()` adresem sąsiedniego demona.
`ClientHandler` jest wyłącznie dla portu klientów, gdzie nadawca jest ustalany z rejestracji.

## Zakres do wykonania w zadaniu 24

1. Osobny listener na `peerPort` oraz obsługa połączeń przychodzących.
2. Connect do endpointów z routingu oraz okresowy reconnect po błędzie lub rozłączeniu.
3. Zgodne rozstrzyganie jednoczesnego connectu obu stron i obsługa jednego połączenia na parę peerów.
4. Podłączenie wątków odczytu i zapisu do powyższych metod.
5. Próby na prawdziwych demonach: wysłanie w obie strony, pośrednik, zatrzymanie peera,
   wiadomości w kolejce podczas jego nieobecności i ich dostarczenie po ponownym uruchomieniu.
