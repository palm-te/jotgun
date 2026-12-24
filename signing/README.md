# สำรองกุญแจลงนาม JotGun

ไฟล์ `debug.keystore.gpg` เป็นสำเนาที่เข้ารหัสด้วย GnuPG ตรวจสอบใบรับรองกับ APK รุ่น 0.3.6 แล้ว เก็บรหัสกู้คืนในตัวจัดการรหัสผ่านแยกจาก GitHub ห้ามนำรหัสกู้คืนหรือไฟล์ที่ถอดรหัสแล้วเข้า Git

## กู้คืนบนเครื่องที่เชื่อถือได้

เปิด Terminal ในโฟลเดอร์นี้บน macOS หรือ Linux ที่ติดตั้ง GnuPG และ JDK แล้ว รันคำสั่งต่อไปนี้และกรอกรหัสกู้คืนเมื่อ GnuPG ถาม

```sh
umask 077
mkdir -p "$HOME/.jotgun-android"
gpg --output "$HOME/.jotgun-android/debug.keystore" --decrypt debug.keystore.gpg
```

หากมีไฟล์เดิมอยู่แล้ว ให้สำรองก่อนเขียนทับ จากโฟลเดอร์หลักของโปรเจกต์ สร้าง APK โดยกำหนดตำแหน่งกุญแจสำหรับการ build นี้

```sh
ANDROID_USER_HOME="$HOME/.jotgun-android" ./gradlew assembleDebug
```

ก่อนแจก APK ใช้ `apksigner verify --print-certs` กับ APK เดิมและ APK ใหม่ ตรวจว่า SHA-256 ของใบรับรองตรงกัน
