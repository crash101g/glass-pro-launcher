<div align="center">

<img src="docs/banner.png" alt="Glass Pro Launcher のアイコン" width="360">

# Glass Pro Launcher

### Fire TV で、Apple TV のような使い心地を。

Fire TV と Android TV のための、Apple TV 風のシンプルなホーム画面です。
広告なし、ごちゃごちゃなし、パソコン不要。

[English](README.md) · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · **日本語** · [한국어](README.ko.md) · [Français](README.fr.md)

<br>

https://github.com/user-attachments/assets/b1d7d732-cfc4-4589-bab3-ee92b436d2bc

</div>

## 特長

<table>
  <tr>
    <td colspan="2" valign="top">
      <h3>🎬 自分の動画を背景に</h3>
      スマホから写真や短い動画（最大 4K）を送ると、ホーム画面の背景になります。動画はまずテレビで試し再生し、なめらかに再生できるものだけを使います。リモコンを置いてしばらくすると Dock が消え、時計と動画だけが残ります。ボタンを押せば戻ります。
      <br><br>
      <img src="docs/live-background-4.0.gif" alt="動画が背景：Dock とボタンが消えて時計だけになる" width="640">
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🪟 本物のガラス</h3>
      <b>すりガラス</b>は後ろの動画をリアルタイムでぼかします（Android 12 以降、GPU で処理。それより前は動画の背景ならクリアガラスになります）。<b>クリアガラス</b>は背景が透けて見えます。ガラスの縁には明るいベベルがあり、フォーカス枠に近い側で光ります。画像の背景では、クリアガラスの縁がレンズのように背景を曲げ、かすかな色のにじみも出ます（「画質」）。すりガラスは明るく、ぼかしが控えめで、色鮮やかさを保ち、縁では厚いガラスのように背景を屈折させ（「画質」）、明るい背景では少し暗く（とても暗い背景では少し明るく）なるので文字が読みやすく、クリアガラスは透明なままです。ガラスには柔らかい影と厚みがあり、フォーカス枠も同じベベルでガラスに揃えています。これらの効果は、詳細設定の「画面効果」を「バランス」か「画質」にすると働きます。Dock と時計は小さくでき、Dock には 4、5、6 個のアプリを置けます。<b>コンパクト</b>にすると、大きな時計の代わりに小さなガラスの時刻表示だけになり、上に移動するとトップバーのボタンに弾けて広がり、離れると元に戻ります。ボタンのメニューも同じ弾む動きで飛び出し、Dock のガラスのすぐ上まで伸び（開いている間は Dock 上のアプリ名が消えます）、長いときはスクロールします（次の行が少し見えるので、続きがあると分かります）。ガラスのフォーカス枠も、トップバー・Dock・アプリの間を移るとき、メニューの選択が動くとき、アプリを移動で持ち上げて置くときに弾みます。
    </td>
    <td width="50%" valign="top"><img src="docs/compact-menu-4.4.jpg" alt="動画背景の上のすりガラスとコンパクト時計の設定メニュー"></td>
  </tr>
  <tr>
    <td colspan="2" valign="top">
      <h3>💎 4.6 の新しいガラス：光をとらえるガラス</h3>
      上から順に、「画質」効果でのベーシック、すりガラス、クリアガラス：縁には明るいベベル、下には柔らかい影。すりガラスは後ろの色を残したまま縁で屈折させ、クリアガラスの縁はレンズのように背景を曲げます。メニューや Wi-Fi／Bluetooth の状態表示も同じガラスです。
      <br><br>
      <img src="docs/glass-4.6.jpg" alt="カラフルな画像の上のベーシック、すりガラス、クリアガラスの Dock" width="640">
      <br><br>
      <img src="docs/glass-menus-4.6.jpg" alt="すりガラスのアプリメニューと Bluetooth の状態" width="640">
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>✨ Apple TV のようにすっきり</h3>
      大きなガラスのタイル、静かな Dock と時計。広告もおすすめ枠もありません。下を押すと、すべてのアプリが整然と並びます。
    </td>
    <td valign="top"><img src="docs/all-apps-4.4.jpg" alt="Dock の下にすべてのアプリ"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎨 自分好みに</h3>
      アプリでメニューを押すと、<b>移動</b>、<b>非表示</b>、<b>名前の変更</b>、自分の<b>アイコン</b>への変更ができます。たまにしか使わないアプリは 🔗 ボタンの<b>ショートカット</b>へ。
    </td>
    <td valign="top"><img src="docs/app-menu-4.4.jpg" alt="アプリのメニュー：アプリ情報、移動、非表示、その他"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📱 スマホで設定</h3>
      テレビの <b>QR</b> ボタンをスマホで読み取ると：
      <ul>
        <li>背景、ガラス、Dock、アイコンを変更</li>
        <li>アプリをドラッグして並べ替え（Dock への出し入れも）</li>
        <li><b>Push APK</b> でアプリをテレビに送る</li>
        <li><b>GitHub サブスクリプション</b>で GitHub のアプリを最新に保つ</li>
        <li>設定をバックアップして別のテレビで復元</li>
      </ul>
      すべて家のネットワーク内で完結します。
    </td>
    <td valign="top"><img src="docs/phone-settings-4.0.jpg" alt="スマホ設定ページの表示タブ：ガラスの種類、Dock のサイズ" width="400"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>💻 パソコン不要</h3>
      Glass Pro Launcher はテレビ上で自分で権限を設定します。<b>常に許可</b>に一度チェックすれば、<b>設定 › ADB Shell</b> が緑 🟢 になり、テレビで直接 adb コマンドを実行できます。
      <br><br>
      <sub>設定中だけ VPN を使い、テレビ自身の adb に接続します。データはテレビの外に出ません。うまくいかない場合は<a href="README.md#get-it">パソコンから権限を設定</a>してください。</sub>
    </td>
    <td valign="top"><img src="docs/settings-4.4.jpg" alt="ADB Shell の横に緑の点がある設定メニュー"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎏 鯉の池のスクリーンセーバー</h3>
      池はあなたの地域の本当の空に合わせて変わります：晴れ、夕暮れ、霧、雨、夜。
    </td>
    <td valign="top"><img src="docs/pond-4.0.jpg" alt="夜の鯉の池のスクリーンセーバー"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🌏 11 言語</h3>
      English, 繁體中文, 简体中文, Français, 日本語, 한국어, Deutsch, Español, Português (Brasil), Italiano, Русский。テレビの言語設定に関係なく選べます。
    </td>
    <td valign="top"><img src="docs/language-4.4.jpg" alt="言語メニュー"></td>
  </tr>
</table>

**ほかにも:** 🎵 上部に再生中の曲 · 📶 Wi-Fi、有線 LAN、Bluetooth の状態をひと目で · 🏠 ホームボタンでいつでも Glass Pro Launcher のドックの先頭アプリに戻る（Fire OS 6 でも） · 🆕 アップデートのたびに新機能をお知らせ · ⬆️ GitHub から自動アップデート · 🛡️ 設定で問題が起きても安全な表示で起動 · 🪶 約 1.1 MB、オープンソース、トラッキングなし、広告なし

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
