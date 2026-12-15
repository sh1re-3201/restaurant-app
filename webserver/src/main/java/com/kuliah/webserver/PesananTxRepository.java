package com.kuliah.webserver;

import com.kuliah.webserver.Dtos.MenuItem;
import com.kuliah.webserver.Dtos.OrderDetail;
import com.kuliah.webserver.Dtos.OrderItemDetail;
import com.kuliah.webserver.Dtos.OrderSummary;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PesananTxRepository {

    public record IdempotencyRecord(String id, String hashPermintaan) {}

    private final JdbcClient jdbcClient;

    public PesananTxRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<MenuItem> findActiveMenu() {
        return jdbcClient.sql("""
                SELECT kode_makanan, nama_makanan, harga_rupiah
                FROM makanan
                WHERE aktif = 1
                ORDER BY nama_makanan, kode_makanan
                """)
                .query((rs, rowNum) -> new MenuItem(
                        rs.getString("kode_makanan"),
                        rs.getString("nama_makanan"),
                        rs.getInt("harga_rupiah")
                ))
                .list();
    }

    public Optional<OrderDetail> findDetail(String id) {
        Optional<OrderSummary> headerOpt = jdbcClient.sql("""
                SELECT CAST(id AS CHAR) AS id,
                       nomor_meja,
                       status,
                       DATE_FORMAT(dibuat_pada, '%Y-%m-%dT%H:%i:%sZ') AS dibuat_pada
                FROM pesanan
                WHERE id = CAST(? AS UNSIGNED)
                """)
                .param(id)
                .query((rs, rowNum) -> new OrderSummary(
                        rs.getString("id"),
                        rs.getInt("nomor_meja"),
                        rs.getString("status"),
                        rs.getString("dibuat_pada")
                ))
                .optional();

        if (headerOpt.isEmpty()) {
            return Optional.empty();
        }
        OrderSummary header = headerOpt.get();

        List<OrderItemDetail> items = jdbcClient.sql("""
                SELECT kode_makanan, nama_makanan, harga_satuan_rupiah, jumlah_porsi
                FROM detail_pesanan
                WHERE pesanan_id = CAST(? AS UNSIGNED)
                ORDER BY kode_makanan
                """)
                .param(id)
                .query((rs, rowNum) -> {
                    int harga = rs.getInt("harga_satuan_rupiah");
                    int jumlah = rs.getInt("jumlah_porsi");
                    return new OrderItemDetail(
                            rs.getString("kode_makanan"),
                            rs.getString("nama_makanan"),
                            harga,
                            jumlah,
                            harga * jumlah
                    );
                })
                .list();

        int total = 0;
        for (OrderItemDetail item : items) {
            total += item.subtotal_rupiah();
        }

        return Optional.of(new OrderDetail(
                header.id(),
                header.nomor_meja(),
                header.status(),
                header.dibuat_pada(),
                items,
                total
        ));
    }

    public List<OrderSummary> findOrders(String sebelum, String startUtc, String endUtc) {
        StringBuilder sql = new StringBuilder("""
                SELECT CAST(id AS CHAR) AS id,
                       nomor_meja,
                       status,
                       DATE_FORMAT(dibuat_pada, '%Y-%m-%dT%H:%i:%sZ') AS dibuat_pada
                FROM pesanan
                """);
        List<Object> params = new ArrayList<>();
        List<String> conditions = new ArrayList<>();

        if (startUtc != null && endUtc != null) {
            conditions.add("dibuat_pada >= ? AND dibuat_pada < ?");
            params.add(startUtc);
            params.add(endUtc);
        }
        if (sebelum != null) {
            conditions.add("id < CAST(? AS UNSIGNED)");
            params.add(sebelum);
        }
        if (!conditions.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", conditions));
        }
        sql.append(" ORDER BY pesanan.id DESC LIMIT 51");

        return jdbcClient.sql(sql.toString())
                .params(params)
                .query((rs, rowNum) -> new OrderSummary(
                        rs.getString("id"),
                        rs.getInt("nomor_meja"),
                        rs.getString("status"),
                        rs.getString("dibuat_pada")
                ))
                .list();
    }

    @Transactional
    public OrderDetail insertOrderTx(int nomorMeja, Map<String, Integer> sortedPorsi, String kunci, String hash) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcClient.sql("""
                INSERT INTO pesanan (nomor_meja, kunci_permintaan, hash_permintaan)
                VALUES (?, ?, ?)
                """)
                .params(nomorMeja, kunci, hash)
                .update(keyHolder);

        String pesananId = Objects.requireNonNull(keyHolder.getKey(), "Gagal membaca ID pesanan baru.").toString();

        List<String> codes = new ArrayList<>(sortedPorsi.keySet());
        String placeholders = String.join(", ", codes.stream().map(c -> "?").toList());
        List<MenuItem> foundMenu = jdbcClient.sql(
                        "SELECT kode_makanan, nama_makanan, harga_rupiah FROM makanan WHERE aktif = 1 AND kode_makanan IN (" + placeholders + ")")
                .params(codes)
                .query((rs, rowNum) -> new MenuItem(
                        rs.getString("kode_makanan"),
                        rs.getString("nama_makanan"),
                        rs.getInt("harga_rupiah")
                ))
                .list();

        Set<String> foundCodes = new LinkedHashSet<>();
        for (MenuItem m : foundMenu) {
            foundCodes.add(m.kode_makanan());
        }
        List<String> missing = codes.stream().filter(c -> !foundCodes.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw new ApiException(422, "Menu tidak tersedia: " + String.join(", ", missing));
        }

        for (MenuItem m : foundMenu) {
            jdbcClient.sql("""
                    INSERT INTO detail_pesanan
                    (pesanan_id, kode_makanan, nama_makanan, harga_satuan_rupiah, jumlah_porsi)
                    VALUES (CAST(? AS UNSIGNED), ?, ?, ?, ?)
                    """)
                    .params(pesananId, m.kode_makanan(), m.nama_makanan(), m.harga_rupiah(), sortedPorsi.get(m.kode_makanan()))
                    .update();
        }

        return findDetail(pesananId)
                .orElseThrow(() -> new IllegalStateException("Detail pesanan baru tidak ditemukan."));
    }

    public Optional<IdempotencyRecord> findByIdempotencyKey(String kunci) {
        return jdbcClient.sql("""
                SELECT CAST(id AS CHAR) AS id, hash_permintaan
                FROM pesanan
                WHERE kunci_permintaan = ?
                """)
                .param(kunci)
                .query((rs, rowNum) -> new IdempotencyRecord(
                        rs.getString("id"),
                        rs.getString("hash_permintaan")
                ))
                .optional();
    }

    @Transactional
    public OrderDetail updateStatusTx(String id, String targetStatus, String requiredOrigin) {
        Optional<String> currentOpt = jdbcClient.sql("""
                SELECT status FROM pesanan WHERE id = CAST(? AS UNSIGNED) FOR UPDATE
                """)
                .param(id)
                .query(String.class)
                .optional();

        if (currentOpt.isEmpty()) {
            throw new ApiException(404, "Pesanan tidak ditemukan.");
        }

        String current = currentOpt.get();
        if (!current.equals(targetStatus)) {
            if (!current.equals(requiredOrigin)) {
                throw new ApiException(409, "Perubahan status tidak diizinkan.");
            }
            jdbcClient.sql("UPDATE pesanan SET status = ? WHERE id = CAST(? AS UNSIGNED)")
                    .params(targetStatus, id)
                    .update();
        }

        return findDetail(id)
                .orElseThrow(() -> new ApiException(404, "Pesanan tidak ditemukan."));
    }
}
