# DB 백업

운영 MySQL 백업은 컨테이너가 아니라 호스트의 systemd 타이머가 맡는다. 매일 04:00(KST)에 `mysqldump | gzip | age` 로 바로 암호화해 `/var/backups/duit-mysql/` 에 저장하고, 최근 7개를 남긴다. 실패하면 `DISCORD_ERROR_WEBHOOK_URL` 로 알린다.

서버에는 공개키(`recipients.txt`)만 둔다. 복호화 키는 서버 밖에 보관한다.

## 설치

CD 는 이 파일들을 서버에 복사하지 않는다. 처음 설치하거나 파일을 바꿨을 때 서버에서 직접 설치한다.

```bash
sudo apt-get install -y age
sudo install -d -m 755 /etc/duit-backup
sudo install -m 644 recipients.txt /etc/duit-backup/recipients.txt
sudo install -m 755 duit-mysql-backup /usr/local/sbin/duit-mysql-backup
sudo install -m 644 duit-mysql-backup.service duit-mysql-backup.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now duit-mysql-backup.timer
sudo systemctl start duit-mysql-backup.service   # 한 번 돌려 보고 journalctl -u duit-mysql-backup 확인
```

## 복원

복호화 키가 있는 곳에서 푼다.

```bash
age -d -i <키 파일> <백업>.sql.gz.age | gunzip | mysql -h <호스트> -u <사용자> -p <DB>
```

## 키 교체

`age-keygen -o <새 키 파일>` 의 공개키로 `recipients.txt` 를 바꾸고 다시 설치한다. 그 전에 만든 백업은 예전 키로만 풀린다.
