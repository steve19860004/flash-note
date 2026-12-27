# 一鍵閃記

按一下，把畫面上的**時間、地址、電話、取件碼**記下來，再按一下就能加行事曆、導航、撥號。Android 用，免 root、免費、開源、沒有網路權限。

教學與下載：<https://steve19860004.github.io/timeline-macrodroid-guide/flashnote.html>

## 怎麼用
- 在任何 App 按懸浮的「閃」按鈕，或下拉選單的「一鍵閃記」磁貼。
- 選取文字，在選單裡選「一鍵閃記」；文字和圖片也可以用「分享」傳過來。
- 面板會列出抓到的重點，改好再按「存起來」。

## 做法
- 先用無障礙服務讀目前畫面的文字；讀不到才截一張圖，用包在 App 裡的 ML Kit 文字辨識。兩者都在手機上完成。
- 抓重點是固定規則（`Parser.kt`），不用 AI、不花額度。規則測試：`gradle :app:parserCheck`。
- 簡訊驗證碼（OTP）故意不抓。

## 需求
Android 11 以上、ARM64。

## 授權
GPLv3，附專有函式庫連結例外（Google ML Kit）。黑盒子與自動恢復參考了 GVoice Air（Apache-2.0）的做法，程式自行撰寫。
功能靈感來自 OPPO ColorOS「一鍵閃記」與榮耀「任意門」，獨立製作，與這兩家公司無關。本程式不提供任何擔保。

## ☕ 支持開發・回報問題
- [請開發者喝杯咖啡](https://steve19860004.github.io/timeline-macrodroid-guide/support.html?app=flashnote)
- [回報 bug／提建議](https://github.com/steve19860004/flash-note/issues/new/choose)（請附機型、系統版本和操作步驟）
