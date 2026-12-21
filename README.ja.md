<div align="center">

<img src="docs/banner.png" alt="Glass Pro Launcher のアイコン" width="360">

# Glass Pro Launcher

### Fire TV で、Apple TV のような使い心地を。

Fire TV と Android TV のための、Apple TV 風のシンプルなホーム画面です。
広告なし、ごちゃごちゃなし、パソコン不要。

[English](README.md) · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · **日本語** · [한국어](README.ko.md) · [Français](README.fr.md)

<br>

https://github.com/user-attachments/assets/b48f2536-5b4a-4bda-ad3d-6344dcc808ce

</div>

## 特長

<table>
  <tr>
    <td colspan="2" valign="top">
      <h3>🎬 自分の動画を背景に</h3>
      スマホから写真や短い動画（最大 4K）を送ると、ホーム画面の背景になります。動画はまずテレビで試し再生し、なめらかに再生できるものだけを使います。リモコンを置いてしばらくすると Dock が消え、時計と動画だけが残ります。ボタンを押せば戻ります。
      <br><br>
      <img src="docs/live-background-4.6.gif" alt="動画が背景：Dock とボタンが消えて時計だけになる" width="640">
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🪟 本物のガラス</h3>
      <b>すりガラス</b>は動画をリアルタイムでぼかし、<b>クリア</b>ガラスは背景を透かします。大きな時計のままでも、<b>コンパクト</b>にして時刻を小さなガラスのピルにし、上に移動するとボタンが弾けるように出てくる形にもできます（左右どちらにも置け、音楽の再生中は伸びて曲名を表示）。メニューとフォーカス枠は動くたびに軽く弾みます。
    </td>
    <td width="50%" valign="top"><img src="docs/compact-menu-4.6.jpg" alt="動画背景の上のすりガラスとコンパクト時計の設定メニュー"></td>
  </tr>
  <tr>
    <td colspan="2" valign="top">
      <h3>💎 4.6 の新しいガラス：光をとらえるガラス</h3>
      上からベーシック、すりガラス、クリアガラス。縁が光をとらえ、やわらかな影で奥行きが出て、縁は本物のガラスのように背景を曲げます。画面効果を「画質」にするとすべて見られます。
      <br><br>
      <img src="docs/glass-4.6.jpg" alt="カラフルな画像の上のベーシック、すりガラス、クリアガラスの Dock" width="640">
      <br><br>
      <img src="docs/glass-menus-4.6.jpg" alt="すりガラスのアプリメニューとネットワークの状態" width="640">
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>✨ Apple TV のようにすっきり</h3>
      大きなガラスのタイル、静かな Dock と時計。広告もおすすめ枠もありません。下を押すと、すべてのアプリが整然と並びます。
    </td>
    <td valign="top"><img src="docs/all-apps-4.6.jpg" alt="Dock の下にすべてのアプリ"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📦 スマホからアプリをインストール・更新</h3>
      <b>Push APK</b>：スマホで .apk、.apks、.xapk を選ぶだけでテレビにインストール。Downloader も USB も不要です。
      <br><br>
      <b>GitHub サブスクリプション</b>：アプリを GitHub のページに紐づけると、自分で更新できないアプリも常に最新に保たれます。
    </td>
    <td valign="top"><img src="docs/phone-more-4.6.jpg" alt="スマホページの Push APK と GitHub サブスクリプション" width="400"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎨 自分好みに</h3>
      アプリでメニューを押すと、<b>移動</b>、<b>非表示</b>、<b>名前の変更</b>、自分の<b>アイコン</b>への変更ができます。たまにしか使わないアプリは 🔗 ボタンの<b>ショートカット</b>へ。
    </td>
    <td valign="top"><img src="docs/app-menu-4.6.jpg" alt="アプリのメニュー：アプリ情報、移動、非表示、その他"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📱 スマホで設定</h3>
      テレビの <b>QR</b> ボタンをスマホで読み取ると：
      <ul>
        <li>背景、ガラス、Dock、アイコンを変更</li>
        <li>アプリをドラッグして並べ替え（Dock への出し入れも）</li>
        <li>設定をバックアップして別のテレビで復元</li>
      </ul>
      すべて家のネットワーク内で完結します。
    </td>
    <td valign="top"><img src="docs/phone-settings-4.6.jpg" alt="スマホ設定ページの表示タブ：画面効果" width="400"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>💻 パソコン不要</h3>
      <b>Android 7 から最新の Fire TV・Google TV・Android TV まで完全対応</b>。直接接続（ポート 5555）と Android 11+ のワイヤレスデバッグ 6 桁ペアリングコードの両方で、権限設定も ADB コマンド実行もパソコン不要です。<b>設定 › ADB Shell</b> が緑 🟢 になれば完了。
      <br><br>
      <sub>直接接続は設定中だけローカル VPN を使用（データはテレビ外に出ません）。ワイヤレスデバッグはペアリング後に暗号化 TLS で直接実行され、VPN 不要です。うまくいかない場合は<a href="README.md#get-it">パソコンから権限を設定</a>できます。</sub>
    </td>
    <td valign="top"><img src="docs/settings-4.6.jpg" alt="ADB Shell の横に緑の点がある設定メニュー"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎏 鯉の池のスクリーンセーバー</h3>
      池はあなたの地域の本当の空に合わせて変わります：晴れ、夕暮れ、霧、雨、夜。
    </td>
    <td valign="top"><img src="docs/pond-4.6.jpg" alt="夜の鯉の池のスクリーンセーバー"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🌏 11 言語</h3>
      English, 繁體中文, 简体中文, Français, 日本語, 한국어, Deutsch, Español, Português (Brasil), Italiano, Русский。テレビの言語設定に関係なく選べます。
    </td>
    <td valign="top"><img src="docs/language-4.6.jpg" alt="言語メニュー"></td>
  </tr>
</table>

**ほかにも:** 🎵 上部に再生中の曲（長い曲名は一度スクロールして全部表示。ホーム画面ではリモコンの早戻し / 早送りで前後の曲へ） · 📶 Wi-Fi、有線 LAN、Bluetooth の状態をひと目で · 🏠 ホームボタンでいつでも Glass Pro Launcher のドックの先頭アプリに戻る（Fire OS 6 でも） · 🆕 アップデートのたびに新機能をお知らせ · ⬆️ GitHub から自動アップデート · 🛡️ 設定で問題が起きても安全な表示で起動 · 🪶 約 927 KB、オープンソース、トラッキングなし、広告なし

## 🔐 初回起動：Glass Pro Launcher が求める権限

Glass Pro Launcher を応援していただきありがとうございます！

**このあと 2 つの確認が表示されます**

1. **接続リクエスト（VPN）：** 一度だけ使用し、テレビ本体の ADB に接続するためのものです。どのサーバーも経由せず、設定が終わると自動的に閉じます。
2. **「USB デバッグを許可しますか？」：** 「常に許可」にチェックを入れて「OK」を押してください。

**有効にする権限**（すべてテレビ上で完了し、パソコンは不要です）

- `WRITE_SECURE_SETTINGS`：ホームボタンのサービスをオンのまま保つ
- `ACCESS_FINE_LOCATION`：Wi-Fi 名を読み取る（位置情報は読み取りません）
- `READ_EXTERNAL_STORAGE`：「アイコンを変更」で写真を選ぶ
- `REQUEST_INSTALL_PACKAGES`：アプリから直接アップデートをインストール
- 通知へのアクセス：「再生中」で曲の情報を表示し、再生を操作
- ユーザー補助サービス：ホームボタンで Glass Pro Launcher に戻り、操作のない時間を検知して鯉の池を表示
- `BLUETOOTH_CONNECT`（Android 12 以降）：Bluetooth ボタンにオン / オフを表示
- `ACCESS_RESTRICTED_SETTINGS`（Android 13 以降）：サイドロードしたアプリでもホームボタンのサービスを有効に保つ（Google TV では手動の「制限付き設定を許可」が表示されないことが多い）
- `GET_USAGE_STATS`、`SYSTEM_ALERT_WINDOW`、`DUMP`（Fire OS 6 のみ）：Fire OS 6 はホームボタンのサービスに対応していないため、これらで代わりを務め、鯉の池のために操作のない時間を検知

**ADB Shell の緑のランプ**

設定が終わると、設定 › ADB Shell に緑のランプが表示されます。ユーザー補助サービスや通知へのアクセスをオフにした場合、Fire OS の大型アップデート後、またはアプリを再インストールした場合は赤に変わります。設定 › ADB Shell › 「権限をもう一度設定」で元に戻せます。

## インストール

1. **テレビで:** 設定 › My Fire TV › バージョン情報 で、名前を 7 回クリック。開発者オプションで
   **ADB デバッグ** と、Downloader の **不明なアプリのインストール** をオンにします。
2. **APK をインストール:** アプリストアから **Downloader** を入れて、コード **7175518** か、次のアドレスを入力します。

   ```
   https://github.com/kennethlo321/glass-pro-launcher/releases/latest/download/GlassProLauncher.apk
   ```

3. **Glass Pro Launcher を開き**、VPN のリクエストを許可して **常に許可** にチェック。これで完了です。ホームボタンを押してください。

新しいバージョンはテレビの **設定 › アップデート** からインストールできます。自分でビルドする方法やパソコンから権限を設定する方法は [英語版](README.md#get-it) をご覧ください。

## ☕ Glass Pro Launcher を応援する

Glass Pro Launcher は無料で、広告もトラッキングもありません。自分の時間を使って作っています。気に入ってもらえたら、コーヒー 1 杯の応援が今後の改善の力になります。ありがとうございます！

<a href="https://buymeacoffee.com/kennethlo1w"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me a Coffee" height="50"></a>

## おすすめ：BV Pro

<a href="https://github.com/kennethlo321/bv-pro"><img src="https://raw.githubusercontent.com/kennethlo321/bv-pro/master/icon.png" alt="BV Pro" width="120"></a>

[BV Pro](https://github.com/kennethlo321/bv-pro) は同じ作者による Android TV 向けの bilibili クライアントです。同じガラス風デザインで再生がより安定し、毎日自動で更新を確認します。

## クレジット

Glass Pro Launcher は次のオープンソースプロジェクトをもとにしています。詳しくは [英語版](README.md#credits-and-licences) をご覧ください。
[Glass TV](https://github.com/R4maa/glass-tv-launcher)（R4maa）、
[Fire TV Glass](https://github.com/ivantrj/firetv-glass-launcher)（ivantrj）、
[nagomi](https://github.com/msk1039/nagomi)（鯉の池、非商用のみ）、
[Stickman](https://github.com/MohamedNofal/stickman)（パソコン不要の adb）。

Kenneth と Anthropic の **[Claude Code](https://claude.com/claude-code)** で作りました。

<div align="center">
<br>
<sub>Apple、Amazon、Google とは関係ありません。Apple TV、Fire TV、Google TV、Android TV は各社の商標です。</sub>
</div>
