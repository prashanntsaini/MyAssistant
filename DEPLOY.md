# Public deploy guide (Hinglish)

Do hisse hain: **1) Server** (Render) aur **2) App** (signed APK). Dono ke baad koi bhi user app install karke seedha use kar sakta hai, token daalne ki zarurat nahi.

## 0. Pehle ye samajh lo
- Har user ka AI use **aapki API keys** se hota hai, to bill aapka hai. Isliye free users ko chhota daily limit milta hai (`FREE_DAILY_LIMIT`, abhi 40) aur sab free users ka total cap hai (`GLOBAL_DAILY_LIMIT`, abhi 3000). Cap poora hone par server "aaj ke liye full" bolta hai. Ye cap hi aapke bill ka asli bachav hai.
- Claude (paid) aur ElevenLabs voice free users ke liye **band** hain. Sirf owner token se chalte hain.
- Server restart par usage counter zero ho jaata hai (sab memory mein hai). Isliye `GLOBAL_DAILY_LIMIT` ko restart-safe bachav na samjho; provider dashboards par bhi spending limit lagao.

## 1. Server (Render)
1. Repo GitHub par push karo.
2. Render > New > Blueprint > repo chuno (`render.yaml` apne aap padh lega).
3. Environment mein daalo: `GEMINI_API_KEYS` (kam se kam ek; live voice isi se chalta hai), baaki keys optional, aur `SUPPORT_EMAIL` (aapka contact email, privacy page par dikhega).
4. Deploy ke baad kholo: `https://<aapka-naam>.onrender.com/health` (ok:true aana chahiye) aur `/privacy`, `/terms`.
5. Free plan 15 minute idle ke baad so jaata hai, pehla request ~50 sec leta hai. Public ke liye `render.yaml` mein `plan: starter` karo.
6. Docker pasand ho to `proxy/Dockerfile` hai (Fly.io, Railway, VPS).

Owner token (`APP_TOKEN`) Render ne banaya hai. Use kisi ko mat do; `/status` aur `/admin/usage` isi se dekhte hain. Kisi user ko block karna ho: `POST /admin/revoke {"id": "..."}`.

## 2. App ko apne server par point karo
`app/src/main/java/com/myassistant/data/SettingsStore.kt` mein `DEFAULT_SERVER_URL` apne Render URL par badlo. Isi URL par app pehli baar `/signup` karke free token le leta hai.

## 3. Signing key (ek baar)
```
keytool -genkeypair -v -keystore release.jks -alias myassistant -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.jks     # Mac: base64 -i release.jks
```
**release.jks aur uska password kahin safe jagah backup karo.** Kho gaye to purane users ko update nahi de paoge. Repo mein kabhi commit mat karo (`.gitignore` mein block hai).

GitHub repo > Settings > Secrets and variables > Actions mein 4 secrets:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

## 4. Release nikalo
```
git tag v4.0
git push origin v4.0
```
GitHub Actions pehle server tests chalata hai, phir signed APK banata hai aur **Releases** page par `Mevora-Android.apk` laga deta hai. Bina signing secrets ke tag build jaan-bujhkar fail hota hai, taaki galti se test-signed APK public na ho.

## 5. Users tak kaise pahunchao
- **Seedha APK (sabse aasaan):** GitHub Releases ya apni website ka link. User ko "Unknown sources se install" allow karna padega, aur Accessibility / Notification access wizard se dena hoga.
- **Play Store:** abhi mushkil hai. App Accessibility Service se dusre apps chalata hai aur SMS bhejta/call karta hai; Play ki policy in dono par sakht hoti hai (alag declaration form, aur SMS/call permissions aam taur par sirf default handler apps ko). Submit karne se pehle Play policy khud padho; reject hone ka khatra hai. Store listing ke liye `https://<aapka-naam>.onrender.com/privacy` privacy policy URL ke taur par kaam aata hai.

## 6. Launch se pehle check
- [ ] `/health`, `/privacy`, `/terms` khulte hain
- [ ] Naye phone par app install: token daale bina assistant jawab deta hai
- [ ] Settings mein `GLOBAL_DAILY_LIMIT` aur `FREE_DAILY_LIMIT` apne bajat ke hisaab se
- [ ] Gemini/Anthropic dashboard par spending alert
- [ ] Privacy policy padh li aur apne hisaab se badli (ye ek template hai, legal salah nahi)
- [ ] Release APK par call/SMS ka "Haan/Nahi" confirm, banking apps ka block, aur STOP button test kiya

## Limits (sach-sach)
- Signup ka per-IP cap `X-Forwarded-For` se IP leta hai; proxy ke peeche ye nakli ho sakta hai. Isliye global cap zaroori hai.
- Ek hi phone ka device id same user id deta hai, par koi data clear karke ya nakli device id bhejkar naya free token le sakta hai (per-IP cap aur global cap se rokta hai, poori tarah nahi).
- Build maine Gradle chalakar test nahi kiya (yahan internet nahi tha). Server tests chalaye aur pass hue; Android build pehli baar GitHub Actions ya Android Studio mein chalao.
