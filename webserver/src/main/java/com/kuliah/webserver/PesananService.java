package com.kuliah.webserver;

import com.kuliah.webserver.Dtos.OrderDetail;
import com.kuliah.webserver.Dtos.OrderListResponse;
import com.kuliah.webserver.Dtos.OrderSummary;
import com.kuliah.webserver.PesananTxRepository.IdempotencyRecord;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

@Service
public class PesananService {

    private static final Pattern ID_PATTERN = Pattern.compile("^[1-9][0-9]{0,19}\\z");
    private static final Pattern KODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_-]{0,19}\\z");
    private static final Pattern DATE_PATTERN = Pattern.compile("^[0-9]{4}-[0-9]{2}-[0-9]{2}\\z");
    private static final Pattern IDEMPOTENCY_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,80}\\z");

    private static final ZoneId WIB = ZoneId.of("Asia/Jakarta");
    private static final DateTimeFormatter STRICT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter UTC_SQL_FMT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    private static final Map<String, String> ALLOWED_TRANSITIONS = Map.of(
            "diproses", "baru",
            "selesai", "diproses",
            "dibatalkan", "baru"
    );

    public record CreatedOrderResult(int httpStatus, OrderDetail detail) {}

    private final PesananTxRepository repository;
    private final JsonMapper strictJsonMapper;

    public PesananService(PesananTxRepository repository, JsonMapper jsonMapper) {
        this.repository = repository;
        this.strictJsonMapper = jsonMapper.rebuild()
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build();
    }

    public OrderListResponse listOrders(Map<String, String[]> queryParams) {
        String sebelum = null;
        if (queryParams.containsKey("sebelum")) {
            String rawSebelum = firstParam(queryParams, "sebelum");
            validateUnsignedId(rawSebelum, "Parameter sebelum harus berupa ID yang valid.");
            sebelum = rawSebelum;
        }

        String startUtc = null;
        String endUtc = null;
        if (queryParams.containsKey("tanggal_awal") || queryParams.containsKey("tanggal_akhir")) {
            LocalDate awal = parseDateParam(firstParam(queryParams, "tanggal_awal"), "tanggal_awal");
            LocalDate akhir = parseDateParam(firstParam(queryParams, "tanggal_akhir"), "tanggal_akhir");
            if (awal.isAfter(akhir)) {
                throw new ApiException(400, "Tanggal awal harus sama dengan atau sebelum tanggal akhir.");
            }
            startUtc = UTC_SQL_FMT.format(awal.atStartOfDay(WIB).toInstant());
            endUtc = UTC_SQL_FMT.format(akhir.plusDays(1).atStartOfDay(WIB).toInstant());
        }

        List<OrderSummary> rows = new ArrayList<>(repository.findOrders(sebelum, startUtc, endUtc));
        boolean hasMore = rows.size() > 50;
        if (hasMore) {
            rows.remove(rows.size() - 1);
        }
        String nextCursor = hasMore ? rows.get(49).id() : null;
        return new OrderListResponse(rows, nextCursor);
    }

    public OrderDetail getOrderDetail(String id) {
        validateUnsignedId(id, "Sertakan ID pesanan yang valid.");
        return repository.findDetail(id)
                .orElseThrow(() -> new ApiException(404, "Pesanan tidak ditemukan."));
    }

    public CreatedOrderResult createOrder(HttpServletRequest request) {
        JsonNode body = readJsonObject(request);

        JsonNode mejaNode = body.get("nomor_meja");
        if (mejaNode == null || !mejaNode.isIntegralNumber() || !mejaNode.canConvertToInt()) {
            throw new ApiException(422, "Nomor meja harus bilangan bulat 1–999.");
        }
        int meja = mejaNode.intValue();
        if (meja < 1 || meja > 999) {
            throw new ApiException(422, "Nomor meja harus bilangan bulat 1–999.");
        }

        JsonNode itemsNode = body.get("items");
        if (itemsNode == null || !itemsNode.isArray() || itemsNode.size() < 1 || itemsNode.size() > 50) {
            throw new ApiException(422, "Isi items dengan 1–50 makanan.");
        }

        TreeMap<String, Integer> sortedPorsi = new TreeMap<>();
        for (JsonNode item : itemsNode) {
            JsonNode kodeNode = item.isObject() ? item.get("kode_makanan") : null;
            JsonNode jumlahNode = item.isObject() ? item.get("jumlah_porsi") : null;

            if (kodeNode == null || !kodeNode.isString() || !KODE_PATTERN.matcher(kodeNode.asString()).matches()) {
                throw new ApiException(422, "Gunakan kode makanan dari daftar menu.");
            }
            String kode = kodeNode.asString();

            if (jumlahNode == null || !jumlahNode.isIntegralNumber() || !jumlahNode.canConvertToInt()) {
                throw new ApiException(422, "Jumlah porsi harus bilangan bulat 1–999.");
            }
            int jumlah = jumlahNode.intValue();
            if (jumlah < 1 || jumlah > 999) {
                throw new ApiException(422, "Jumlah porsi harus bilangan bulat 1–999.");
            }

            if (sortedPorsi.containsKey(kode)) {
                throw new ApiException(422, "Gabungkan jumlah porsi untuk kode " + kode + ".");
            }
            sortedPorsi.put(kode, jumlah);
        }

        String kunci = request.getHeader("Idempotency-Key");
        if (kunci != null && !IDEMPOTENCY_PATTERN.matcher(kunci).matches()) {
            throw new ApiException(400, "Idempotency-Key tidak valid.");
        }

        String hash = computeRequestHash(meja, sortedPorsi);

        try {
            OrderDetail created = repository.insertOrderTx(meja, sortedPorsi, kunci, hash);
            return new CreatedOrderResult(201, created);
        } catch (DuplicateKeyException ex) {
            if (kunci == null) {
                throw ex;
            }
            IdempotencyRecord existing = repository.findByIdempotencyKey(kunci)
                    .orElseThrow(() -> ex);
            if (!existing.hashPermintaan().equals(hash)) {
                throw new ApiException(409, "Idempotency-Key sudah dipakai untuk pesanan lain.");
            }
            OrderDetail detail = repository.findDetail(existing.id())
                    .orElseThrow(() -> new ApiException(404, "Pesanan tidak ditemukan."));
            return new CreatedOrderResult(200, detail);
        }
    }

    public OrderDetail updateOrderStatus(String id, HttpServletRequest request) {
        validateUnsignedId(id, "Sertakan ID pesanan yang valid.");
        JsonNode body = readJsonObject(request);
        JsonNode statusNode = body.get("status");
        if (statusNode == null || !statusNode.isString()) {
            throw new ApiException(422, "Sertakan status dalam body JSON.");
        }
        String targetStatus = statusNode.asString();
        String requiredOrigin = ALLOWED_TRANSITIONS.get(targetStatus);
        if (requiredOrigin == null) {
            throw new ApiException(422, "Status tujuan harus diproses, selesai, atau dibatalkan.");
        }
        return repository.updateStatusTx(id, targetStatus, requiredOrigin);
    }

    private JsonNode readJsonObject(HttpServletRequest request) {
        String contentType = request.getContentType();
        String mediaType = contentType == null
                ? ""
                : contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!"application/json".equals(mediaType)) {
            throw new ApiException(415, "Gunakan Content-Type application/json.");
        }

        byte[] raw;
        try {
            raw = request.getInputStream().readNBytes(65537);
        } catch (IOException e) {
            throw new ApiException(400, "Body permintaan tidak dapat dibaca.");
        }
        if (raw.length > 65536) {
            throw new ApiException(413, "Body permintaan terlalu besar.");
        }
        if (raw.length == 0) {
            throw new ApiException(400, "Format JSON tidak valid.");
        }

        JsonNode node;
        try {
            node = strictJsonMapper.readTree(raw);
        } catch (JacksonException e) {
            throw new ApiException(400, "Format JSON tidak valid.");
        }
        if (node == null || !node.isObject()) {
            throw new ApiException(400, "Body harus berupa objek JSON.");
        }
        return node;
    }

    private String computeRequestHash(int meja, TreeMap<String, Integer> sortedPorsi) {
        try {
            String canonicalJson = strictJsonMapper.writeValueAsString(List.of(meja, sortedPorsi));
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha256.digest(canonicalJson.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (JacksonException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Gagal menghitung hash permintaan.", e);
        }
    }

    private static void validateUnsignedId(String value, String errorMessage) {
        if (value == null || !ID_PATTERN.matcher(value).matches()) {
            throw new ApiException(400, errorMessage);
        }
        try {
            Long.parseUnsignedLong(value);
        } catch (NumberFormatException e) {
            throw new ApiException(400, errorMessage);
        }
    }

    private static LocalDate parseDateParam(String value, String paramName) {
        String errorMsg = "Sertakan " + paramName + " dengan tanggal valid berformat YYYY-MM-DD.";
        if (value == null || !DATE_PATTERN.matcher(value).matches()) {
            throw new ApiException(400, errorMsg);
        }
        try {
            LocalDate parsed = LocalDate.parse(value, STRICT_DATE);
            if (parsed.getYear() == 0) {
                throw new ApiException(400, errorMsg);
            }
            return parsed;
        } catch (DateTimeParseException e) {
            throw new ApiException(400, errorMsg);
        }
    }

    private static String firstParam(Map<String, String[]> params, String key) {
        String[] values = params.get(key);
        if (values == null || values.length != 1) {
            return null;
        }
        return values[0];
    }
}
