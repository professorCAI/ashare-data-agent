-- 课设增补：自选股 + 问答反馈
CREATE TABLE IF NOT EXISTS watchlist (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(10)  NOT NULL,
  note        VARCHAR(200) NULL,
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_watchlist_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自选股';

CREATE TABLE IF NOT EXISTS answer_feedback (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  session_id  VARCHAR(64)  NOT NULL,
  message_id  BIGINT       NULL,
  vote        TINYINT      NOT NULL COMMENT '1 有用 / -1 没用',
  comment     VARCHAR(500) NULL,
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_feedback_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='问答反馈（点赞 / 点踩）';
