# 奇奇桌寵（Qiqi Pet Android）🐱

把你家可愛的「奇奇」變成專屬的 Android 懸浮桌面小寵物！  
牠可以在手機桌面和任何 App 最上層散步、發呆眨眼、翻肚睡覺，點一下還會跳起來冒愛心跟講話，按住可以拎起來甩，靠近螢幕邊緣還會貼牆爬行！

---

## ✨ 功能特色

- **懸浮穿透不擋操作**：只在奇奇身上可點擊／拖曳，其他區域完全穿透，不影響滑手機、看影片或聊天。
- **奇奇專屬 Q 版造型**：還原倒 V 白臉、棕黑虎斑、粉橘鼻、酒紅項圈＋小銀鈴＋**亮黃色大圓吊牌**，還有經典**翻肚大字睡姿**！
- **豐富互動**：
  - **點一下**：開心跳躍、飄出粉紅愛心＋隨機可愛台詞泡泡。
  - **點兩下**：叫醒睡著的奇奇或撒嬌。
  - **長按拖曳**：從腋下把奇奇拎起來，放手會依甩動速度掉落與地面彈跳！
  - **貼牆爬行**：走到或被拖到螢幕左右邊框，會抓著螢幕邊緣往上／下爬。
- **通知欄快速控制**：可隨時「暫時隱藏／喚回奇奇」、「讓奇奇回到底部」或「關閉」。
- **自訂設定**：支援即時調整奇奇大小（`72dp`～`168dp`）、物理開關與增刪專屬台詞。

---

## 💻 先在電腦上試玩互動預覽

不用等打包，直接用瀏覽器打開專案內的：
`preview/index.html`

就能在電腦畫面上直接點奇奇、抓起來甩、看牠貼牆爬行和翻肚睡覺！

---

## 📱 3 步驟免費拿到 APK 裝進 Android 手機

這台電腦如果沒有安裝 Android Studio／JDK，可以直接用 **GitHub Actions 免費雲端自動打包 APK**：

1. **建立 GitHub 倉庫**：
   到 [GitHub](https://github.com/new) 登入並建立一個新的 Repository（例如取名 `qiqi-pet-android`，公開或私人皆可）。
2. **上傳整個專案資料夾**：
   在新建的 Repository 頁面點 **uploading an existing file**，把 `qiqi-pet-android` 資料夾內的**所有檔案與資料夾**（特別要包含 `.github` 隱藏資料夾、 `app`、`build.gradle.kts`、`settings.gradle.kts`、`gradle`、`gradle.properties`）拖曳上傳並點 **Commit changes**。
   > 小提醒：若直接用網頁拖曳有時會漏掉 `.github` 資料夾，建議使用 GitHub Desktop、Git 指令，或確認上傳後 Repository 內看得到 `.github/workflows/build-apk.yml`。
3. **下載並安裝 APK**：
   - 上傳完成後，點開 Repository 上方的 **Actions** 分頁。
   - 等約 2～3 分鐘看到 **Build Qiqi Pet Android APK** 變成綠色勾勾 ✅。
   - 點進該次建置結果，在最下方 **Artifacts** 下載 `qiqi-pet-debug-apk`（解壓縮後即為 `qiqi-pet-debug.apk`）。
   - 把 `qiqi-pet-debug.apk` 傳到 Android 手機點擊安裝（若系統提示「允許安裝未知應用程式」，開啟即可）。
   - 打開「**奇奇桌寵**」App → 開啟「**顯示在其他應用程式上層**」權限 → 點擊「**召喚奇奇到螢幕**」！

---

## 🛠️ 本機使用 Android Studio 建置

如果你有安裝 Android Studio：
1. 直接以 Android Studio 開啟 `qiqi-pet-android` 資料夾。
2. 等待 Gradle Sync 完成。
3. 接上開啟 USB 偵錯的 Android 手機，按下 Run（▶）即可直接安裝執行。
