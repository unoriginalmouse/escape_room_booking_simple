package app;

import java.time.*;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@SpringBootApplication
@RestController
@RequestMapping("/api/bookings")
public class App {
    private final JdbcTemplate db;
    public App(JdbcTemplate db) { this.db = db; }
    public static void main(String[] args) { SpringApplication.run(App.class, args); }

    record Request(String name, String email, int partySize, LocalDate date, int hour,
                   String cardName, String cardLast4, String cardExpiry) {}

    static final String SELECT = "SELECT b.id, DATE_FORMAT(b.start_time,'%Y-%m-%d %H:%i') time, r.name room, "
            + "g.name game_master, b.party_size, r.price FROM booking b JOIN room r ON r.id=b.room_id "
            + "JOIN game_master g ON g.id=b.gm_id JOIN customer c ON c.id=b.customer_id ";

    @PostMapping
    @Transactional
    public ResponseEntity<?> book(@RequestBody Request q) {
        if (q.date() == null || q.date().getDayOfWeek().getValue() > 5 || q.hour() < 9 || q.hour() > 16)
            return bad("Choose Monday to Friday, between 9 AM and 5 PM.");
        LocalDateTime start = q.date().atTime(q.hour(), 0);
        if (start.isBefore(LocalDateTime.now())) return bad("Choose a future time.");
        if (q.partySize() < 1 || q.partySize() > 8) return bad("Party size must be 1 to 8.");

        // First free room that is big enough
        var rooms = db.queryForList("SELECT id FROM room r WHERE max_players>=? AND NOT EXISTS "
                        + "(SELECT 1 FROM booking b WHERE b.room_id=r.id AND b.start_time=?) ORDER BY max_players, id LIMIT 1",
                Integer.class, q.partySize(), start);
        // A game master who works that weekday and is free
        var staff = db.queryForList("SELECT gm_id FROM shift s WHERE weekday=? AND NOT EXISTS "
                        + "(SELECT 1 FROM booking b WHERE b.gm_id=s.gm_id AND b.start_time=?) ORDER BY RAND() LIMIT 1",
                Integer.class, q.date().getDayOfWeek().getValue(), start);
        if (rooms.isEmpty() || staff.isEmpty()) return bad("That time is full. Please pick another.");

        db.update("INSERT INTO customer (name,email) VALUES (?,?) ON DUPLICATE KEY UPDATE name=VALUES(name)",
                q.name(), q.email());
        int customer = db.queryForObject("SELECT id FROM customer WHERE email=?", Integer.class, q.email());
        db.update("INSERT INTO booking (customer_id,room_id,gm_id,start_time,party_size) VALUES (?,?,?,?,?)",
                customer, rooms.get(0), staff.get(0), start, q.partySize());
        int id = db.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        db.update("INSERT INTO payment (booking_id,card_name,card_last4,card_expiry) VALUES (?,?,?,?)",
                id, q.cardName(), q.cardLast4(), q.cardExpiry());
        return ResponseEntity.ok(db.queryForMap(SELECT + "WHERE b.id=?", id));
    }

    @GetMapping
    public List<Map<String, Object>> find(@RequestParam String email) {
        return db.queryForList(SELECT + "WHERE c.email=? ORDER BY b.start_time", email);
    }

    @DeleteMapping("/{id}")
    public void cancel(@PathVariable int id, @RequestParam String email) {
        db.update("DELETE FROM booking WHERE id=? AND customer_id=(SELECT id FROM customer WHERE email=?)", id, email);
    }

    private ResponseEntity<String> bad(String message) { return ResponseEntity.badRequest().body(message); }
}