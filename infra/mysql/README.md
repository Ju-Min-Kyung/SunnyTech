# SunnyTech 로컬 MySQL

저장소 루트에서 실행한다. Docker Compose가 MySQL 8.4와 `sunnytech` 데이터베이스를 준비한다.

1. `backend/.env`에 다음 세 값을 설정한다. 기존 공공데이터 키와 배치 설정은 유지한다. 비밀번호는 각자 `openssl rand -hex 24`로 생성해 넣는다.

   ```dotenv
   SPRING_DATASOURCE_URL='jdbc:mysql://localhost:3306/sunnytech'
   SPRING_DATASOURCE_USERNAME=sunnytech
   SPRING_DATASOURCE_PASSWORD=<생성한 비밀번호>
   ```

2. DB를 시작한다.

   ```sh
   docker compose --env-file backend/.env up -d --wait mysql
   ```

3. 초기화된 테이블을 확인한다.

   ```sh
   docker compose --env-file backend/.env exec mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -u "$MYSQL_USER" "$MYSQL_DATABASE" -e "SHOW TABLES"'
   ```

처음 생성된 볼륨에 [초기 스키마](init/001-schema.sql)가 적용된다. `docker compose --env-file backend/.env down` 후 다시 시작해도 데이터가 유지된다. 기존 볼륨에서는 초기 SQL과 계정 생성이 다시 실행되지 않으므로 스키마가 바뀌면 해당 변경 SQL을 별도로 적용한다.

3306 포트를 이미 쓰고 있다면 `backend/.env`에 `MYSQL_PORT=3307`을 추가하고 JDBC URL도 3307로 맞춘다. 호스트에서 백엔드를 실행할 때는 같은 파일의 `SPRING_DATASOURCE_*` 세 값을 실행 환경에 설정한다.
