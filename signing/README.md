# สำรองกุญแจลงนาม JotGun

ไฟล์ `debug.keystore.gpg` (สำเนาที่เข้ารหัสด้วย GnuPG) ถูกย้ายไปเก็บแยกไว้ใน private repository [`palm-te/jotgun-signing`](https://github.com/palm-te/jotgun-signing/tree/main/signing) และส่งเข้า GitHub Actions ผ่าน Repository Secrets (`SIGNING_KEYSTORE_GPG_BASE64` + `SIGNING_RECOVERY_PASSWORD`) แทนการเก็บไว้ใน repo สาธารณะ ห้ามนำไฟล์ keystore ที่ถอดรหัสแล้วหรือรหัสกู้คืนเข้า Git

## กู้คืนบนเครื่องที่เชื่อถือได้

ดาวน์โหลดไฟล์ `debug.keystore.gpg` จาก private repo `palm-te/jotgun-signing/signing/` มาไว้บน macOS หรือ Linux ที่ติดตั้ง GnuPG และ JDK แล้ว รันคำสั่งต่อไปนี้และกรอกรหัสกู้คืนเมื่อ GnuPG ถาม

```sh
umask 077
mkdir -p "$HOME/.jotgun-android"
gpg --output "$HOME/.jotgun-android/debug.keystore" --decrypt debug.keystore.gpg
```

หากมีไฟล์เดิมอยู่แล้ว ให้สำรองก่อนเขียนทับ จากโฟลเดอร์หลักของโปรเจกต์ สร้าง APK โดยกำหนดตำแหน่งกุญแจสำหรับการ build นี้

```sh
ANDROID_USER_HOME="$HOME/.jotgun-android" ./gradlew assembleDebug
```

ก่อนแจก APK ใช้ `apksigner verify --print-certs` กับ APK เดิมและ APK ใหม่ ตรวจว่า SHA-256 ของใบรับรองตรงกัน (`0ff346bddbe024b93c49197c4396f619965e7c24f922fc35e8c5b7723261ca25`)
