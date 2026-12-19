-- Each token belongs to a single reporting account. No public download endpoint.
CREATE TABLE report_uploads (
    owner_id BIGINT NOT NULL,
    token CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    mime VARCHAR(30) NOT NULL,
    content MEDIUMBLOB NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY(owner_id, token),
    INDEX idx_upload_expiry(expires_at),
    FOREIGN KEY(owner_id) REFERENCES users(id)
);
