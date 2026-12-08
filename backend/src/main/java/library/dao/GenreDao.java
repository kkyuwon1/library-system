package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import library.db.DataAccessException;
import library.db.Database;
import library.model.Genre;

/** bookgenres 표를 다룬다. */
public final class GenreDao {
    private final Database db;

    public GenreDao(Database db) {
        this.db = db;
    }

    public List<Genre> list() {
        String sql = "SELECT GenreID, GenreName FROM bookgenres ORDER BY GenreID";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Genre> genres = new ArrayList<>();
            while (rs.next()) {
                genres.add(new Genre(rs.getInt("GenreID"), rs.getString("GenreName")));
            }
            return genres;
        } catch (SQLException e) {
            throw new DataAccessException("장르 목록을 읽지 못했습니다: " + e.getMessage(), e);
        }
    }

    public boolean exists(int genreId) {
        String sql = "SELECT 1 FROM bookgenres WHERE GenreID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, genreId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("장르를 확인하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
