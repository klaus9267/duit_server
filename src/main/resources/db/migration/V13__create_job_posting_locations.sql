-- 채용공고 위치 검색 (가까운 순, 반경)
--
-- 근무지 주소를 행정안전부 주소기반산업지원서비스 API 로 좌표(UTM-K, 미터)로 바꿔 둔다.
-- 이 좌표는 보안각서에 따라 국외로 반출하거나 인터넷·모바일로 표시할 수 없다.
-- 서버 안에서 거리 계산에만 쓰고, API 응답·로그·외부 서비스로 내보내지 않는다.
--
-- address_locations: 정규화한 주소 하나당 한 행. 같은 주소의 공고가 여러 개여도 API 는 한 번만 부른다.
--   utmk_x, utmk_y: UTM-K(EPSG:5179) 좌표를 미터 단위 정수로 반올림한 값. 거리 계산을 정수로 해서
--   DB 와 애플리케이션이 같은 결과를 낸다 (커서 계산이 어긋나지 않게).
--   status: PENDING(대기) / RESOLVED(성공) / NOT_FOUND(주소 없음) / FAILED(일시 오류)
--   next_attempt_at: NOT_FOUND·FAILED 를 다시 시도할 시각
-- job_posting_locations: 공고 → 주소. 공고가 바뀌면(updated_at) 다시 매핑한다.
CREATE TABLE address_locations (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    address         VARCHAR(255) NOT NULL,
    utmk_x          INT          NULL,
    utmk_y          INT          NULL,
    status          VARCHAR(20)  NOT NULL,
    attempts        INT          NOT NULL,
    next_attempt_at DATETIME(6)  NULL,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_address_locations_address UNIQUE (address),
    INDEX idx_address_locations_status_next (status, next_attempt_at),
    INDEX idx_address_locations_xy (utmk_x, utmk_y)
);

CREATE TABLE job_posting_locations (
    job_posting_id      BIGINT      NOT NULL,
    address_location_id BIGINT      NOT NULL,
    updated_at          DATETIME(6) NOT NULL,
    PRIMARY KEY (job_posting_id),
    INDEX idx_job_posting_locations_address (address_location_id),
    CONSTRAINT fk_job_posting_locations_posting FOREIGN KEY (job_posting_id) REFERENCES job_postings (id) ON DELETE CASCADE,
    CONSTRAINT fk_job_posting_locations_address FOREIGN KEY (address_location_id) REFERENCES address_locations (id)
);
