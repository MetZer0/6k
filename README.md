# ขยายภาพสำหรับ Android

แอป Kotlin แบบออฟไลน์สำหรับเลือกภาพ ขยายด้วยตัวกรอง Lanczos และบันทึกเป็น PNG ผ่านตัวเลือกไฟล์ของ Android

## ความสามารถ

- เลือกรูปผ่าน Android document picker โดยไม่ขอสิทธิ์เข้าถึงไฟล์ทั้งหมด
- กำหนดด้านยาวเป้าหมายได้สูงสุด 6144 พิกเซล (6K) โดยรักษาสัดส่วนภาพ
- ประมวลผลด้วย Lanczos และปรับแนวภาพตาม EXIF
- ประเมินหน่วยความจำก่อนเริ่ม แสดงความคืบหน้า และแจ้งเมื่อภาพเสี่ยงใช้ทรัพยากรเกินไป
- ประมวลผลในเครื่อง ไม่อัปโหลดภาพ

การขยายแบบ Lanczos เพิ่มจำนวนพิกเซลด้วยการคำนวณจากพิกเซลเดิม ไม่ได้สร้างรายละเอียดใหม่เหมือน AI ค่า 6K ในแอปหมายถึงด้านยาว 6144 พิกเซล โดยรักษาสัดส่วนภาพ หากภาพต้นฉบับมีด้านยาวถึง 6144 พิกเซลหรือมากกว่า จะไม่ขยายเพิ่มภายใต้เพดานนี้ แอปยังตรวจหน่วยความจำก่อนเริ่มประมวลผล

## เปิดและสร้าง APK

แอปรองรับ Android 8.0 (API 26) ขึ้นไป และใช้ Android SDK 35

1. ติดตั้ง [Android Studio](https://developer.android.com/studio) ซึ่งมี JDK สำหรับ build รวมอยู่ด้วย
2. เปิดโฟลเดอร์โปรเจกต์นี้ใน Android Studio แล้วตั้ง Gradle JDK เป็น **Embedded JDK** (JDK 17)
3. ใน SDK Manager ติดตั้ง **Android SDK Platform 35** แล้วกด **Sync Project with Gradle Files** เพื่อดาวน์โหลด Gradle 8.9 และ dependency ที่จำเป็น
4. เลือก **Build > Build Bundle(s) / APK(s) > Build APK(s)**
5. เมื่อ build สำเร็จ กด **Locate** จาก notification หรือเปิดไฟล์นี้:
   `app\build\outputs\apk\debug\app-debug.apk`
6. ส่งไฟล์ APK ไปยังโทรศัพท์ Android แล้วเปิดไฟล์เพื่อติดตั้ง หากระบบถาม ให้ยืนยันอนุญาตติดตั้งแอปจากแหล่งนี้

หรือเปิด Terminal ที่โฟลเดอร์โปรเจกต์ (ต้องมี JDK 17) แล้วรัน:

```powershell
.\gradlew.bat assembleDebug
```

คำสั่งนี้จะดาวน์โหลด Gradle 8.9 ผ่าน wrapper ครั้งแรก และสร้าง APK ที่ตำแหน่งเดียวกับข้อ 5

APK ในโฟลเดอร์ `debug` ใช้สำหรับทดสอบ ไม่ใช่รุ่นเผยแพร่บน Play Store

## สร้าง APK และดาวน์โหลดผ่าน GitHub

มี workflow ที่ `.github/workflows/android-apk.yml` เมื่อ push โค้ดหรือเปิด workflow เอง ระบบจะ build debug APK และเก็บเป็น artifact ไว้ 7 วัน

1. สร้าง repository ใหม่บน GitHub แล้วนำโฟลเดอร์โปรเจกต์นี้ขึ้น repository (เช่นใช้ GitHub Desktop หรือ `git push`)
2. เปิดแท็บ **Actions** ของ repository และเปิดใช้งาน workflow หาก GitHub ขออนุญาต
3. push โค้ดเพื่อให้ build อัตโนมัติ หรือเลือก **Build Android APK > Run workflow**
4. เปิดรายการ run ที่สำเร็จ แล้วดาวน์โหลด artifact ชื่อ `image-upscaler-debug-apk`
5. แตกไฟล์ ZIP ที่ดาวน์โหลด จะพบ `app-debug.apk` สำหรับติดตั้งทดสอบบนโทรศัพท์
