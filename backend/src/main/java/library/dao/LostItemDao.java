package library.dao;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.Database;
import library.model.LostItem;

/** 습득물(lostitems). 목록은 습득일이 늦은 것부터. */
public final class LostItemDao {
    private static final String ITEMS =
            "SELECT LostItemID, Type, FoundLocation, FoundDate, Status, ProcessedDate, Note FROM lostitems ";

    private final Database db;

    public LostItemDao(Database db) {
        this.db = db;
    }

    public <T> T transaction(Jdbc.Work<T> work) {
        return Jdbc.transaction(db, "습득물을", work);
    }

    /**
     * @param status 상태 코드, null 이면 모두
     * @param q 종류·습득 장소 부분 검색어, null 이면 모두
     */
    public List<LostItem> find(String status, String q) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (status != null) {
            where.add("Status = ?");
            params.add(status);
        }
        if (q != null) {
            where.add("(Type LIKE ? OR FoundLocation LIKE ?)");
            params.add("%" + q + "%");
            params.add("%" + q + "%");
        }
        String sql = ITEMS + (where.isEmpty() ? "" : "WHERE " + String.join(" AND ", where) + " ")
                + "ORDER BY FoundDate DESC, LostItemID DESC";
        return Jdbc.query(db, "습득물을", sql, LostItemDao::item, params.toArray());
    }

    public Optional<LostItem> item(int id) {
        return Jdbc.first(Jdbc.query(db, "습득물을", ITEMS + "WHERE LostItemID = ?", LostItemDao::item, id));
    }

    public Optional<LostItem> lock(Connection c, int id) throws SQLException {
        return Jdbc.first(Jdbc.query(c, ITEMS + "WHERE LostItemID = ? FOR UPDATE", LostItemDao::item, id));
    }

    public int insert(Connection c, String type, String location, LocalDate found) throws SQLException {
        return Jdbc.insert(c, "INSERT INTO lostitems (Type, FoundLocation, FoundDate, Status) VALUES (?, ?, ?, 'KEPT')",
                type, location, found);
    }

    public void update(Connection c, LostItem v) throws SQLException {
        Jdbc.exec(c, "UPDATE lostitems SET Type = ?, FoundLocation = ?, FoundDate = ?, Status = ?, ProcessedDate = ?, "
                + "Note = ? WHERE LostItemID = ?", v.type(), v.foundLocation(), v.foundDate(), v.status(),
                v.processedDate(), v.note(), v.lostItemId());
    }

    private static LostItem item(ResultSet rs) throws SQLException {
        java.sql.Date found = rs.getDate(4);
        java.sql.Date processed = rs.getDate(6);
        return new LostItem(rs.getInt(1), rs.getString(2), rs.getString(3), found == null ? null : found.toLocalDate(),
                rs.getString(5), processed == null ? null : processed.toLocalDate(), rs.getString(7));
    }
}
