CREATE DATABASE IF NOT EXISTS restoran CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE restoran;

CREATE TABLE IF NOT EXISTS makanan (
    kode_makanan VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    nama_makanan VARCHAR(150) NOT NULL,
    harga_rupiah INT UNSIGNED NOT NULL,
    aktif BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS pesanan (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    nomor_meja SMALLINT UNSIGNED NOT NULL,
    status ENUM('baru', 'diproses', 'selesai', 'dibatalkan') NOT NULL DEFAULT 'baru',
    kunci_permintaan VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin,
    hash_permintaan CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    dibuat_pada TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_pesanan_kunci (kunci_permintaan)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS detail_pesanan (
    pesanan_id BIGINT UNSIGNED NOT NULL,
    kode_makanan VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    nama_makanan VARCHAR(150) NOT NULL,
    harga_satuan_rupiah INT UNSIGNED NOT NULL,
    jumlah_porsi SMALLINT UNSIGNED NOT NULL,
    PRIMARY KEY (pesanan_id, kode_makanan),
    CONSTRAINT fk_detail_pesanan FOREIGN KEY (pesanan_id) REFERENCES pesanan (id)
) ENGINE=InnoDB;
