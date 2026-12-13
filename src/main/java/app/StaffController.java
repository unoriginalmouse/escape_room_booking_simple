package app;

import java.util.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/staff")
public class StaffController {
    private final JdbcTemplate db;
    public StaffController(JdbcTemplate db) { this.db = db; }

    static final Map<String, String> REPORTS = Map.of(
        "revenue", "SELECT r.name room, COUNT(b.id) bookings, COUNT(b.id)*r.price revenue FROM room r LEFT JOIN booking b ON b.room_id=r.id GROUP BY r.id, r.name, r.price ORDER BY revenue DESC",
        "busiest_days", "SELECT DAYNAME(start_time) day, COUNT(*) bookings, SUM(party_size) players FROM booking GROUP BY DAYNAME(start_time) ORDER BY bookings DESC",
        "repeat_customers", "SELECT c.name, c.email, COUNT(*) visits FROM customer c JOIN booking b ON b.customer_id=c.id GROUP BY c.id, c.name, c.email HAVING COUNT(*)>1",
        "staff_workload", "SELECT g.name, COUNT(b.id) bookings FROM game_master g LEFT JOIN booking b ON b.gm_id=g.id GROUP BY g.id, g.name ORDER BY bookings DESC",
        "unbooked_rooms", "SELECT name, max_players, price FROM room r WHERE NOT EXISTS (SELECT 1 FROM booking b WHERE b.room_id=r.id)");

    @GetMapping("/reports/{name}")
    public List<Map<String, Object>> report(@PathVariable String name) {
        return db.queryForList(REPORTS.getOrDefault(name, REPORTS.get("revenue")));
    }

    @GetMapping("/rooms")
    public List<Map<String, Object>> rooms() { return db.queryForList("SELECT * FROM room ORDER BY id"); }

    @PostMapping("/rooms")
    public void addRoom(@RequestBody Map<String, String> r) {
        db.update("INSERT INTO room (name,max_players,price) VALUES (?,?,?)", r.get("name"), r.get("max_players"), r.get("price"));
    }

    @PutMapping("/rooms/{id}")
    public void editRoom(@PathVariable int id, @RequestBody Map<String, String> r) {
        db.update("UPDATE room SET name=?, max_players=?, price=? WHERE id=?", r.get("name"), r.get("max_players"), r.get("price"), id);
    }

    @DeleteMapping("/rooms/{id}")
    public void deleteRoom(@PathVariable int id) { db.update("DELETE FROM room WHERE id=?", id); }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<String> error() {
        return ResponseEntity.badRequest().body("Not allowed: the name may be taken, or the room has bookings.");
    }
}
