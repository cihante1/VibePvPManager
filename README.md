<html>
<body>
<!--StartFragment--><html><head></head><body><h1>VibePvPManager</h1>
<p>Paper 1.21.11 için PvP plugini. Geliştirici: <strong>CihanTe</strong></p>
<h2>Özellikler</h2>
<ul>
<li><strong>Hasar yazısı:</strong> Vurduğunda rakipten kaç kalp gittiğini gösterir (action bar ya da imlecin altı).</li>
<li><strong>Kritik kombo:</strong> Art arda kritik vuruşları sayar. Kombo bozulunca örs sesi gelir.</li>
<li><strong>Kill efektleri:</strong> <code>totem</code>, <code>lightning</code>, <code>fire</code>, <code>blood</code>, <code>victory</code> veya <code>random</code>.</li>
<li><strong>Özel hit sesleri:</strong> <code>.ogg</code> dosyanı koy, kaynak paketi otomatik oluşsun.</li>
<li><strong>Combatlog:</strong> 10 saniyelik savaş barı. Savaşta çıkanın eşyaları yere düşer.</li>
<li><strong>Komut engeli:</strong> Savaştayken komut kullanılamaz.</li>
<li><strong>Ek özellikler:</strong> Knockback ayarı, vuruş partikülü, kill serisi duyurusu, kapalı dünyalar.</li>
<li><strong>Dil desteği:</strong> Türkçe ve İngilizce.</li>
</ul>
<h2>Gereksinimler</h2>
<ul>
<li>Paper (veya Purpur) 1.21.11</li>
<li>Java 21 veya üstü</li>
</ul>
<h2>Derleme</h2>
<ul>
<li><strong>Windows:</strong> <code>build.bat</code> dosyasına çift tıkla (JDK 21+ gerekir).</li>
<li><strong>Elle:</strong> <code>mvn clean package</code></li>
<li><strong>GitHub:</strong> Actions sekmesindeki <code>build</code> çalışmasından jar'ı indir.</li>
</ul>
<p>Jar dosyası <code>target/VibePvPManager-1.0.jar</code> olarak çıkar.</p>
<h2>Kurulum</h2>
<ol>
<li>Jar dosyasını sunucunun <code>plugins</code> klasörüne at.</li>
<li>Sunucuyu başlat.</li>
<li><code>plugins/VibePvPManager/config.yml</code> dosyasını düzenle.</li>
<li><code>/vpm reload</code> yaz.</li>
</ol>
<h2>Özel ses ekleme</h2>
<ol>
<li><code>plugins/VibePvPManager/sounds/</code> klasörüne <code>.ogg</code> dosyanı koy. Dosya adında küçük harf, rakam, <code>_</code> ve <code>-</code> kullan.</li>
<li>Config'e sesi yaz. Örneğin <code>sounds/kritik.ogg</code> için:</li>
</ol>
<pre><code class="language-yaml">sound:
  hit: ""                                  # normal vuruş
  critical: "vibepvpmanager:kritik"        # kritik vuruş
</code></pre>
<ol start="3">
<li><code>package.port</code> portunu sunucunda dışarıya aç.</li>
<li><code>/vpm reload</code> yaz ve kaynak paketini kabul et.</li>
</ol>
<h2>Komutlar</h2>

Komut | Açıklama | Yetki
-- | -- | --
/vpm reload (/hit reload) | Ayarları yeniler | OP


<h2>Combatlog ayarları</h2>
<pre><code class="language-yaml">combat:
  enabled: true
  seconds: 10
  kill-on-logout: true
  death-message: true
  block-elytra: true
  pearl-cooldown: 8
  allowed-commands: []   # savaşta izin verilen komutlar, örn. [msg, r]
</code></pre>
<p>Yazıların tamamı config'deki <code>languages</code> bölümünden değiştirilebilir. Dil seçimi için <code>language: tr</code> veya <code>language: en</code> kullan.</p></body></html><!--EndFragment-->
</body>
</html>
