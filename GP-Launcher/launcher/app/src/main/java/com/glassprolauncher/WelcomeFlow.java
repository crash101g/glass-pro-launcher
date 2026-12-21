package com.glassprolauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

/**
 * First-install-only onboarding flow (Language picker -> Welcome to Glass Pro Launcher -> ADB setup).
 * Strictly skipped on every app update so existing users never see it.
 */
final class WelcomeFlow {
    private static final String PREFS = "home";
    private static final String KEY_SHOWN = "welcomeShown";
    private static final String KEY_PENDING_WELCOME = "welcomePending";

    private WelcomeFlow() {}

    static boolean shouldShow(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_PENDING_WELCOME, false)) return true;
        if (prefs.getBoolean(KEY_SHOWN, false)) return false;
        if (!Hardening.IN_APP_ADB) { // hardened fork: setup is done by install.sh, nothing for this flow to do
            prefs.edit().putBoolean(KEY_SHOWN, true).remove(KEY_PENDING_WELCOME).apply();
            return false;
        }
        boolean fresh = isFreshInstall(ctx) && !hasLegacySetup(ctx);
        if (!fresh) {
            prefs.edit().putBoolean(KEY_SHOWN, true).apply();
            return false;
        }
        return true;
    }

    static boolean isPendingWelcome(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PENDING_WELCOME, false);
    }

    static void markLanguagePicked(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PENDING_WELCOME, true).commit();
    }

    static void markDone(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_SHOWN, true)
                .remove(KEY_PENDING_WELCOME)
                .commit();
    }

    private static boolean isFreshInstall(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.firstInstallTime == pi.lastUpdateTime;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean hasLegacySetup(Context ctx) {
        if (ctx.getSharedPreferences("adb_shell", Context.MODE_PRIVATE).getBoolean("asked", false)) return true;
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lastVersion", null) != null;
    }

    static String title() {
        return "Welcome to Glass Pro Launcher";
    }

    static String startButton(Context ctx) {
        switch (Lang.get(ctx)) {
            case "zh-TW": return "開始設定";
            case "zh-CN": return "开始设置";
            case "ja": return "セットアップを開始";
            case "ko": return "설정 시작";
            case "fr": return "Commencer la configuration";
            case "de": return "Einrichtung starten";
            case "es": return "Iniciar configuración";
            case "pt-BR": return "Iniciar configuração";
            case "it": return "Avvia configurazione";
            case "ru": return "Начать настройку";
            default: return "Start setup";
        }
    }

    static String body(Context ctx) {
        switch (Lang.get(ctx)) {
            case "zh-TW": return
                "感謝你支持 Glass Pro Launcher！\n\n"
                + "直接連線（Fire TV / Android TV）：接下來會出現兩個提示\n"
                + "1. 連線要求（VPN）：僅使用一次，用來連接電視本身的 ADB，不經過任何伺服器，設定完成後自動關閉。\n"
                + "2. 「允許 USB 偵錯嗎？」(\"Allow USB debugging?\")：請勾選「一律允許」(\"Always allow\")，再按「確定」(\"OK\")。\n\n"
                + "配對碼連線（Google TV / Android 11+）：若無法自動跳出提示，請按右上角 QR Code 用手機打開設定頁，進入「更多」分頁，在「配對碼連線」輸入電視顯示的 6 位配對碼，即可免電腦完成設定。\n\n"
                + "將會開啟的權限（全程在電視上完成，不需要電腦）\n"
                + "• 無障礙服務：按 Home 鍵回到 Glass Pro Launcher，並偵測閒置時間以顯示錦鯉池\n"
                + "• 通知存取：「播放中」顯示歌曲資訊並控制播放\n"
                + "• WRITE_SECURE_SETTINGS：讓 Home 鍵服務保持開啟\n"
                + "• ACCESS_FINE_LOCATION：讀取 Wi-Fi 名稱（不會讀取你的位置）\n"
                + "• READ_EXTERNAL_STORAGE：「更換圖示」時選擇照片\n"
                + "• REQUEST_INSTALL_PACKAGES：在 App 內直接安裝更新\n"
                + "• ACCESS_RESTRICTED_SETTINGS（Android 13+）：讓側載安裝的 Home 鍵服務保持開啟\n"
                + "• BLUETOOTH_CONNECT（Android 12+）：藍牙按鈕顯示開關狀態\n"
                + "• GET_USAGE_STATS、SYSTEM_ALERT_WINDOW、DUMP（僅 Fire OS 6）：Fire OS 6 不支援 Home 鍵服務，改用這些權限代替，並偵測閒置時間以顯示錦鯉池\n\n"
                + "ADB Shell 綠燈\n"
                + "設定完成後，設定 › ADB Shell 會顯示綠燈。若關閉了無障礙服務或通知存取、系統大版本更新（Fire OS / Google TV），或重新安裝 App，就會變成紅燈；到設定 › ADB Shell › 重新設定權限，或透過手機頁配對碼重新連線即可恢復。";

            case "zh-CN": return
                "感谢你支持 Glass Pro Launcher！\n\n"
                + "直接连接（Fire TV / Android TV）：接下来会出现两个提示\n"
                + "1. 连接请求（VPN）：仅使用一次，用来连接电视本身的 ADB，不经过任何服务器，设置完成后自动关闭。\n"
                + "2. “允许 USB 调试吗？”(\"Allow USB debugging?\")：请勾选“一律允许”(\"Always allow\")，再按“确定”(\"OK\")。\n\n"
                + "配对码连接（Google TV / Android 11+）：若无法自动弹出提示，请按右上角 QR Code 用手机打开设置页，进入“更多”标签页，在“配对码连接”输入电视显示的 6 位配对码，即可免电脑完成设置。\n\n"
                + "将会开启的权限（全程在电视上完成，不需要电脑）\n"
                + "• 无障碍服务：按 Home 键回到 Glass Pro Launcher，并检测闲置时间以显示锦鲤池\n"
                + "• 通知使用权：“正在播放”显示歌曲信息并控制播放\n"
                + "• WRITE_SECURE_SETTINGS：让 Home 键服务保持开启\n"
                + "• ACCESS_FINE_LOCATION：读取 Wi-Fi 名称（不会读取你的位置）\n"
                + "• READ_EXTERNAL_STORAGE：“更换图标”时选择照片\n"
                + "• REQUEST_INSTALL_PACKAGES：在 App 内直接安装更新\n"
                + "• ACCESS_RESTRICTED_SETTINGS（Android 13+）：让侧载安装的 Home 键服务保持开启\n"
                + "• BLUETOOTH_CONNECT（Android 12+）：蓝牙按钮显示开关状态\n"
                + "• GET_USAGE_STATS、SYSTEM_ALERT_WINDOW、DUMP（仅 Fire OS 6）：Fire OS 6 不支持 Home 键服务，改用这些权限代替，并检测闲置时间以显示锦鲤池\n\n"
                + "ADB Shell 绿灯\n"
                + "设置完成后，设置 › ADB Shell 会显示绿灯。若关闭了无障碍服务或通知使用权、系统大版本更新（Fire OS / Google TV），或重新安装 App，就会变成红灯；到设置 › ADB Shell › 重新设置权限，或通过手机页配对码重新连接即可恢复。";

            case "ja": return
                "Glass Pro Launcher をご利用いただきありがとうございます！\n\n"
                + "直接接続（Fire TV / Android TV）：このあと 2 つの確認が表示されます\n"
                + "1. 接続リクエスト（VPN）：一度だけ使用し、テレビ本体の ADB に接続します。外部サーバーは経由せず、完了すると自動で閉じます。\n"
                + "2. 「USB デバッグを許可しますか？」(\"Allow USB debugging?\")：「常に許可」(\"Always allow\") にチェックを入れ、「OK」を押してください。\n\n"
                + "ペアリングコード接続（Google TV / Android 11+）：自動で表示されない場合は右上の QR コードをスマホで開き、「その他」タブの「ペアリングコード接続」にテレビの 6 桁コードを入力するとパソコン不要で設定できます。\n\n"
                + "有効にする権限（すべてテレビ上で完了）\n"
                + "• ユーザー補助サービス：ホームボタンで戻る・鯉の池の待機時間検知\n"
                + "• 通知へのアクセス：「再生中」の曲情報表示と操作\n"
                + "• WRITE_SECURE_SETTINGS：ホームボタンのサービスを維持\n"
                + "• ACCESS_FINE_LOCATION：Wi-Fi 名を読み取り（位置情報は取得しません）\n"
                + "• READ_EXTERNAL_STORAGE：「アイコンを変更」で写真を選択\n"
                + "• REQUEST_INSTALL_PACKAGES：アプリ内からアップデートをインストール\n"
                + "• ACCESS_RESTRICTED_SETTINGS（Android 13+）：サイドロード時のホームボタンサービスを維持\n"
                + "• BLUETOOTH_CONNECT（Android 12+）：Bluetooth の状態表示\n"
                + "• GET_USAGE_STATS / SYSTEM_ALERT_WINDOW / DUMP（Fire OS 6 のみ）：ホームボタンサービスの代替\n\n"
                + "ADB Shell の緑のランプ\n"
                + "設定完了後は設定 › ADB Shell が緑色になります。サービスをオフにした場合、大型システム更新後、または再インストール後は赤くなります。設定 › ADB Shell から再設定するか、スマホ画面のペアリングコードで再接続してください。";

            case "ko": return
                "Glass Pro Launcher를 사용해 주셔서 감사합니다!\n\n"
                + "직접 연결 (Fire TV / Android TV): 곧 두 가지 안내가 표시됩니다\n"
                + "1. 연결 요청 (VPN): TV 자체 ADB 연결에만 한 번 사용되며, 서버를 거치지 않고 완료 후 자동으로 닫힙니다.\n"
                + "2. \"USB 디버깅을 허용하시겠습니까?\" (\"Allow USB debugging?\"): \"항상 허용\" (\"Always allow\") 체크 후 \"확인\" (\"OK\")을 누르세요.\n\n"
                + "페어링 코드 연결 (Google TV / Android 11+): 안내가 뜨지 않으면 오른쪽 위 QR 코드를 휴대폰으로 열고, \"더보기\" 탭의 \"페어링 코드 연결\"에 TV의 6자리 코드를 입력해 설정하세요.\n\n"
                + "허용되는 권한 (컴퓨터 불필요)\n"
                + "• 접근성 서비스: 홈 버튼 리디렉션 및 잉어 연못 대기 시간 감지\n"
                + "• 알림 접근: 재생 중인 곡 표시 및 제어\n"
                + "• WRITE_SECURE_SETTINGS: 홈 버튼 서비스 유지\n"
                + "• ACCESS_FINE_LOCATION: Wi-Fi 이름 읽기 (위치는 읽지 않음)\n"
                + "• READ_EXTERNAL_STORAGE: 아이콘 변경 시 사진 선택\n"
                + "• REQUEST_INSTALL_PACKAGES: 앱에서 업데이트 직접 설치\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): 사이드로드된 홈 버튼 서비스 유지\n"
                + "• BLUETOOTH_CONNECT (Android 12+): 블루투스 상태 표시\n"
                + "• GET_USAGE_STATS / SYSTEM_ALERT_WINDOW / DUMP (Fire OS 6 전용): 홈 버튼 서비스 대체\n\n"
                + "ADB Shell 초록 불\n"
                + "설정 완료 후 설정 › ADB Shell에 초록 불이 표시됩니다. 서비스를 끄거나 큰 OS 업데이트·재설치 후에는 빨간 불이 되며, 설정 › ADB Shell에서 다시 설정하거나 휴대폰 페이지의 페어링 코드로 다시 연결하면 복구됩니다.";

            case "fr": return
                "Merci de soutenir Glass Pro Launcher !\n\n"
                + "Connexion directe (Fire TV / Android TV) : deux demandes vont s'afficher\n"
                + "1. Demande de connexion (VPN) : utilisée une seule fois pour joindre l'ADB de la TV. Aucun serveur externe, fermeture automatique après.\n"
                + "2. « Autoriser le débogage USB ? » (\"Allow USB debugging?\") : cochez « Toujours autoriser » (\"Always allow\"), puis OK.\n\n"
                + "Connexion par code (Google TV / Android 11+) : si la fenêtre ne s'ouvre pas, scannez le QR code en haut à droite avec votre téléphone, ouvrez l'onglet « Plus » et saisissez le code à 6 chiffres dans « Connexion par code ».\n\n"
                + "Autorisations activées (sans ordinateur)\n"
                + "• Accessibilité : redirige Accueil et détecte l'inactivité (bassin de koïs)\n"
                + "• Accès aux notifications : contrôle et infos « En lecture »\n"
                + "• WRITE_SECURE_SETTINGS : garde le bouton Accueil actif\n"
                + "• ACCESS_FINE_LOCATION : lit le nom du Wi-Fi (jamais votre position)\n"
                + "• READ_EXTERNAL_STORAGE : choisit des images pour Changer l'icône\n"
                + "• REQUEST_INSTALL_PACKAGES : installe les mises à jour dans l'app\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+) : garde le service d'accessibilité actif hors Play Store\n"
                + "• BLUETOOTH_CONNECT (Android 12+) : état du bouton Bluetooth\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (Fire OS 6 uniquement) : remplace le service Accueil\n\n"
                + "Voyant vert ADB Shell\n"
                + "Une fois prêt, Réglages › ADB Shell affiche un voyant vert. Il passe au rouge après désactivation, mise à jour majeure ou réinstallation ; relancez la configuration depuis Réglages › ADB Shell ou reconnectez-vous par code sur la page téléphone.";

            case "de": return
                "Vielen Dank für deine Unterstützung von Glass Pro Launcher!\n\n"
                + "Direktverbindung (Fire TV / Android TV): Als Nächstes erscheinen zwei Hinweise\n"
                + "1. Verbindungsanfrage (VPN): einmalig für lokales ADB auf dem TV. Kein Server, schließt sich danach automatisch.\n"
                + "2. „USB-Debugging zulassen?“ (\"Allow USB debugging?\"): „Immer zulassen“ (\"Always allow\") anhaken und OK drücken.\n\n"
                + "Kopplungscode-Verbindung (Google TV / Android 11+): Falls kein Hinweis erscheint, scanne den QR-Code oben rechts mit dem Handy, öffne den Tab „Mehr“ und gib unter „Kopplungscode-Verbindung“ den 6-stelligen Code ein.\n\n"
                + "Berechtigungen (ohne Computer)\n"
                + "• Barrierefreiheit: Home-Taste umleiten & Leerlaufzeit für Koi-Teich\n"
                + "• Benachrichtigungszugriff: Aktuelle Wiedergabe anzeigen & steuern\n"
                + "• WRITE_SECURE_SETTINGS: hält den Home-Button-Dienst aktiv\n"
                + "• ACCESS_FINE_LOCATION: liest den WLAN-Namen (keinen Standort)\n"
                + "• READ_EXTERNAL_STORAGE: Bilder für Symbol ändern auswählen\n"
                + "• REQUEST_INSTALL_PACKAGES: Updates direkt in der App installieren\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): hält den Sideload-Barrierefreiheitsdienst aktiv\n"
                + "• BLUETOOTH_CONNECT (Android 12+): Bluetooth-Status anzeigen\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (nur Fire OS 6): Ersatz für Home-Button-Dienst\n\n"
                + "Grünes ADB-Shell-Licht\n"
                + "Nach der Einrichtung leuchtet Einstellungen › ADB Shell grün. Bei Deaktivierung, großem System-Update oder Neuinstallation wird es rot – dort einfach erneut einrichten oder auf der Handy-Seite per Code neu koppeln.";

            case "es": return
                "¡Gracias por apoyar a Glass Pro Launcher!\n\n"
                + "Conexión directa (Fire TV / Android TV): a continuación aparecerán dos avisos\n"
                + "1. Solicitud de conexión (VPN): se usa solo una vez para conectar al ADB del propio TV. Sin servidores externos; se cierra sola al terminar.\n"
                + "2. «¿Permitir depuración USB?» (\"Allow USB debugging?\"): marca «Permitir siempre» (\"Always allow\") y pulsa OK.\n\n"
                + "Conexión por código (Google TV / Android 11+): si no aparece ningún aviso, escanea el código QR arriba a la derecha con tu móvil, ve a la pestaña «Más» e introduce el código de 6 dígitos en «Conexión por código».\n\n"
                + "Permisos que se activan (sin ordenador)\n"
                + "• Accesibilidad: redirige Inicio y detecta inactividad (estanque koi)\n"
                + "• Acceso a notificaciones: muestra y controla «Reproduciendo ahora»\n"
                + "• WRITE_SECURE_SETTINGS: mantiene activo el servicio del botón Inicio\n"
                + "• ACCESS_FINE_LOCATION: lee el nombre del Wi-Fi (nunca tu ubicación)\n"
                + "• READ_EXTERNAL_STORAGE: elige fotos al cambiar iconos\n"
                + "• REQUEST_INSTALL_PACKAGES: instala actualizaciones desde la app\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): mantiene activo el servicio en apps instaladas fuera de Play Store\n"
                + "• BLUETOOTH_CONNECT (Android 12+): estado del botón Bluetooth\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (solo Fire OS 6): sustituye el servicio de Inicio\n\n"
                + "Luz verde de ADB Shell\n"
                + "Al terminar, Ajustes › ADB Shell mostrará luz verde. Si se desactiva, tras una gran actualización o al reinstalar, se pondrá roja; vuelve a configurar allí o reconecta por código desde la página del móvil.";

            case "pt-BR": return
                "Obrigado por apoiar o Glass Pro Launcher!\n\n"
                + "Conexão direta (Fire TV / Android TV): dois avisos aparecerão a seguir\n"
                + "1. Solicitação de conexão (VPN): usada só uma vez para conectar ao ADB da própria TV. Sem servidores externos; fecha sozinha ao concluir.\n"
                + "2. \"Permitir depuração USB?\" (\"Allow USB debugging?\"): marque \"Sempre permitir\" (\"Always allow\") e toque em OK.\n\n"
                + "Conexão por código (Google TV / Android 11+): se nenhum aviso aparecer, escaneie o QR code no canto superior direito com o celular, abra a aba \"Mais\" e digite o código de 6 dígitos em \"Conexão por código\".\n\n"
                + "Permissões ativadas (sem computador)\n"
                + "• Acessibilidade: redireciona o botão Início e detecta inatividade (lago de carpas)\n"
                + "• Acesso a notificações: exibe e controla \"Tocando agora\"\n"
                + "• WRITE_SECURE_SETTINGS: mantém o serviço do botão Início ativo\n"
                + "• ACCESS_FINE_LOCATION: lê o nome do Wi-Fi (nunca sua localização)\n"
                + "• READ_EXTERNAL_STORAGE: escolhe fotos ao trocar ícones\n"
                + "• REQUEST_INSTALL_PACKAGES: instala atualizações pelo próprio app\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): mantém o serviço ativo para apps instalados via APK\n"
                + "• BLUETOOTH_CONNECT (Android 12+): status do botão Bluetooth\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (somente Fire OS 6): substitui o serviço Início\n\n"
                + "Luz verde do ADB Shell\n"
                + "Quando pronto, Configurações › ADB Shell exibirá luz verde. Ela fica vermelha após desativação, grande atualização ou reinstalação; reconfigurar lá ou reconectar por código na página do celular resolve.";

            case "it": return
                "Grazie per supportare Glass Pro Launcher!\n\n"
                + "Connessione diretta (Fire TV / Android TV): ora compariranno due richieste\n"
                + "1. Richiesta di connessione (VPN): usata una sola volta per collegarsi all'ADB della TV. Nessun server esterno; si chiude da sola al termine.\n"
                + "2. «Consentire debug USB?» (\"Allow USB debugging?\"): seleziona «Consenti sempre» (\"Always allow\") e premi OK.\n\n"
                + "Connessione con codice (Google TV / Android 11+): se non compare alcuna richiesta, scansiona il codice QR in alto a destra con il telefono, apri la scheda «Altro» e inserisci il codice a 6 cifre in «Connessione con codice».\n\n"
                + "Permessi attivati (senza computer)\n"
                + "• Accessibilità: reindirizza Home e rileva inattività (laghetto koi)\n"
                + "• Accesso alle notifiche: info e comandi «In riproduzione»\n"
                + "• WRITE_SECURE_SETTINGS: mantiene attivo il servizio del tasto Home\n"
                + "• ACCESS_FINE_LOCATION: legge il nome del Wi-Fi (mai la posizione)\n"
                + "• READ_EXTERNAL_STORAGE: sceglie foto per Cambia icona\n"
                + "• REQUEST_INSTALL_PACKAGES: installa gli aggiornamenti dall'app\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): mantiene attivo il servizio per APK installati manualmente\n"
                + "• BLUETOOTH_CONNECT (Android 12+): stato del pulsante Bluetooth\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (solo Fire OS 6): sostituisce il servizio Home\n\n"
                + "Spia verde ADB Shell\n"
                + "Al termine, Impostazioni › ADB Shell mostra la spia verde. Diventa rossa dopo disattivazione, aggiornamenti importanti o reinstallazione: riconfigura lì o riconnetti con codice dalla pagina sul telefono.";

            case "ru": return
                "Спасибо за поддержку Glass Pro Launcher!\n\n"
                + "Прямое подключение (Fire TV / Android TV): далее появятся два запроса\n"
                + "1. Запрос подключения (VPN): используется один раз для локального ADB на ТВ. Без внешних серверов, закрывается автоматически.\n"
                + "2. «Разрешить отладку по USB?» (\"Allow USB debugging?\"): отметьте «Всегда разрешать» (\"Always allow\") и нажмите OK.\n\n"
                + "Подключение по коду (Google TV / Android 11+): если запрос не появился, отсканируйте QR-код в правом верхнем углу телефоном, откройте вкладку «Ещё» и введите 6-значный код в разделе «Подключение по коду».\n\n"
                + "Разрешения (без компьютера)\n"
                + "• Спец. возможности: перехват кнопки Home и ожидание для пруда с карпами\n"
                + "• Доступ к уведомлениям: показ и управление «Сейчас играет»\n"
                + "• WRITE_SECURE_SETTINGS: поддерживает работу службы кнопки Home\n"
                + "• ACCESS_FINE_LOCATION: читает имя Wi-Fi (местоположение не читается)\n"
                + "• READ_EXTERNAL_STORAGE: выбор фото при смене иконок\n"
                + "• REQUEST_INSTALL_PACKAGES: установка обновлений из приложения\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): сохраняет службу специальных возможностей для APK\n"
                + "• BLUETOOTH_CONNECT (Android 12+): статус кнопки Bluetooth\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (только Fire OS 6): замена службы Home\n\n"
                + "Зелёный индикатор ADB Shell\n"
                + "После настройки в Настройки › ADB Shell горит зелёный индикатор. После отключения, крупного обновления или переустановки он станет красным — повторите настройку там или переподключитесь по коду на странице телефона.";

            default: return
                "Thanks for supporting Glass Pro Launcher!\n\n"
                + "Direct connection (Fire TV / Android TV): two prompts come up next\n"
                + "1. Connection request (VPN): used only once to reach the TV's own ADB. Nothing goes through any server, and it closes by itself when setup is done.\n"
                + "2. \"Allow USB debugging?\": tick \"Always allow\", then press OK.\n\n"
                + "Pairing code (Google TV / Android 11+): if no prompt appears, scan the QR code in the top-right corner with your phone, open the \"More\" tab, and enter the 6-digit code under \"Pairing code\".\n\n"
                + "Permissions it turns on (all on the TV, no computer needed)\n"
                + "• Accessibility service: Home goes back to Glass Pro Launcher, and idle time shows the koi pond\n"
                + "• Notification access: Now Playing shows the song and controls playback\n"
                + "• WRITE_SECURE_SETTINGS: keeps the Home button service on\n"
                + "• ACCESS_FINE_LOCATION: reads the Wi-Fi name (your location is never read)\n"
                + "• READ_EXTERNAL_STORAGE: picks photos in Change Icon\n"
                + "• REQUEST_INSTALL_PACKAGES: installs updates straight from the app\n"
                + "• ACCESS_RESTRICTED_SETTINGS (Android 13+): lets the Home button service stay on for sideloaded installs\n"
                + "• BLUETOOTH_CONNECT (Android 12+): shows whether Bluetooth is on\n"
                + "• GET_USAGE_STATS, SYSTEM_ALERT_WINDOW, DUMP (Fire OS 6 only): stands in for the Home button service and detects idle time\n\n"
                + "ADB Shell green light\n"
                + "Once set up, Settings › ADB Shell shows a green light. It turns red if accessibility or notification access is switched off, after a major OS update (Fire OS / Google TV), or after reinstalling. Settings › ADB Shell › Set up permissions again (or re-pairing on the phone page) brings it back.";
        }
    }
}