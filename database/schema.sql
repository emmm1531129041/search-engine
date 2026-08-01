CREATE DATABASE IF NOT EXISTS search_engine
    DEFAULT CHARACTER SET utf8mb4;

USE search_engine;

CREATE TABLE IF NOT EXISTS repository (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    fullName VARCHAR(255) NOT NULL,
    htmlUrl VARCHAR(255) NOT NULL,
    readme LONGTEXT,
    repositoryId BIGINT NOT NULL,
    INDEX idx_fullName (fullName),
    UNIQUE INDEX uk_repository_id (repositoryId)
) ENGINE=InnoDB
  AUTO_INCREMENT=10000001
  DEFAULT CHARSET=utf8mb4
  ROW_FORMAT=DYNAMIC
  COMMENT='仓库表';
