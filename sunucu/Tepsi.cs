using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.IO;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;

namespace DaltoncyclesSunucu
{
    /// <summary>Saatin yanindaki simge ve sag tik menusu.</summary>
    public class Tepsi : ApplicationContext
    {
        public static readonly Color SARI = Color.FromArgb(255, 201, 60);
        public static readonly Color YESIL = Color.FromArgb(61, 220, 132);
        public static readonly Color KIRMIZI = Color.FromArgb(255, 90, 95);
        public static readonly Color TURUNCU = Color.FromArgb(255, 160, 40);
        const string CALISTIR_ANAHTARI = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string CALISTIR_ADI = "DaltoncyclesSunucu";

        public readonly Sunucu sunucu;
        public readonly NotifyIcon simge;
        public readonly ContextMenuStrip menu;
        readonly ToolStripLabel durumSatiri, ayrintiSatiri;
        readonly ToolStripMenuItem adresMenu, adresUyariMenu;
        readonly ToolStripMenuItem baslatMenu, durdurMenu, yenidenMenu, otomatikMenu;
        readonly Timer zamanlayici, adresZamanlayici;
        readonly Control arayuz;
        SunucuHali sonHal = (SunucuHali)(-1);

        public Tepsi(string klasor, bool sunucuyuBaslat = true)
        {
            arayuz = new Control();
            arayuz.CreateControl();
            sunucu = new Sunucu(klasor);
            sunucu.HalDegisti += (h, m) => arayuz.BeginInvoke((Action)(() => HalGoster(h, m)));

            menu = new ContextMenuStrip { ShowImageMargin = false, ShowCheckMargin = true, Font = new Font("Segoe UI", 10f), Padding = new Padding(4) };
            var baslik = new ToolStripLabel("Daltoncycles Sunucu") { Font = new Font("Segoe UI", 10f, FontStyle.Bold), Margin = new Padding(8, 4, 8, 0) };
            durumSatiri = new ToolStripLabel("…") { Font = new Font("Segoe UI", 10f, FontStyle.Bold), Margin = new Padding(8, 2, 8, 0) };
            ayrintiSatiri = new ToolStripLabel("") { ForeColor = Color.DimGray, Margin = new Padding(8, 0, 8, 4) };
            baslatMenu = new ToolStripMenuItem("Sunucuyu başlat", null, (s, e) => Arkada(() => sunucu.Baslat()));
            durdurMenu = new ToolStripMenuItem("Sunucuyu durdur", null, (s, e) => DurdurSor());
            yenidenMenu = new ToolStripMenuItem("Yeniden başlat", null, (s, e) => Arkada(() => sunucu.YenidenBaslat()));
            otomatikMenu = new ToolStripMenuItem("Windows açılınca başlat", null, (s, e) => OtomatikDegistir()) { Checked = OtomatikMi() };
            adresMenu = new ToolStripMenuItem("Telefon adresi: öğreniliyor…", null, (s, e) => AdresKopyala());
            adresUyariMenu = new ToolStripMenuItem("⚠ Telefonlar eski adresi kullanıyor — düzelt", null, (s, e) => AdresDosyasiniAc())
            { ForeColor = Color.FromArgb(200, 90, 0), Visible = false };
            menu.Items.AddRange(new ToolStripItem[] {
                baslik, durumSatiri, ayrintiSatiri, new ToolStripSeparator(),
                baslatMenu, durdurMenu, yenidenMenu, new ToolStripSeparator(),
                adresMenu, adresUyariMenu, new ToolStripSeparator(),
                new ToolStripMenuItem("Kayıtları aç", null, (s, e) => KayitlariAc()),
                new ToolStripMenuItem("Klasörü aç", null, (s, e) => Process.Start("explorer.exe", "\"" + sunucu.Klasor + "\"")),
                otomatikMenu, new ToolStripSeparator(),
                new ToolStripMenuItem("Yardım: başka yere kurulum", null, (s, e) => Yardim()),
                new ToolStripMenuItem("Hakkında", null, (s, e) => MessageBox.Show(
                    "Daltoncycles Sunucu 1.0\n\nGrup interkom sunucusunu yönetir.\n\nDeveloped by Mustafa Emre KARTAL",
                    "Daltoncycles Sunucu", MessageBoxButtons.OK, MessageBoxIcon.Information)),
                new ToolStripMenuItem("Çıkış", null, (s, e) => CikisSor()),
            });

            simge = new NotifyIcon { ContextMenuStrip = menu, Visible = true, Text = "Daltoncycles Sunucu" };
            simge.DoubleClick += (s, e) => simge.ShowBalloonTip(3000, "Daltoncycles Sunucu", durumSatiri.Text + "\n" + ayrintiSatiri.Text, ToolTipIcon.Info);
            HalGoster(SunucuHali.Kapali, "");

            zamanlayici = new Timer { Interval = 5000 };
            zamanlayici.Tick += (s, e) => Task.Run(() => { sunucu.Yokla(); arayuz.BeginInvoke((Action)Yenile); });
            zamanlayici.Start();

            if (sunucuyuBaslat) Arkada(() => sunucu.Baslat());

            // Dis IP ve telefonlarin adresi: acilista ve 10 dakikada bir
            adresZamanlayici = new Timer { Interval = 10 * 60 * 1000 };
            adresZamanlayici.Tick += (s, e) => AdresleriYenile();
            adresZamanlayici.Start();
            if (sunucuyuBaslat) AdresleriYenile();
        }

        void Arkada(Func<string> is_)
        {
            Task.Run(() =>
            {
                var hata = is_();
                if (hata != null) arayuz.BeginInvoke((Action)(() => simge.ShowBalloonTip(5000, "Daltoncycles Sunucu", hata, ToolTipIcon.Error)));
            });
        }

        public void HalGoster(SunucuHali h, string mesaj)
        {
            Yenile();
            if (h == sonHal && string.IsNullOrEmpty(mesaj)) return;
            var onceki = sonHal;
            sonHal = h;
            if ((int)onceki < 0) return;
            string balon = !string.IsNullOrEmpty(mesaj) ? mesaj : h switch
            {
                SunucuHali.Calisiyor => "Sunucu çalışıyor",
                SunucuHali.Kapali => "Sunucu durduruldu",
                _ => null,
            };
            if (balon != null)
                simge.ShowBalloonTip(3000, "Daltoncycles Sunucu", balon, h == SunucuHali.Hata ? ToolTipIcon.Error : ToolTipIcon.Info);
        }

        public void Yenile()
        {
            var h = sunucu.Hal;
            string durum, ayrinti = "";
            Color renk;
            switch (h)
            {
                case SunucuHali.Calisiyor:
                    durum = "● Çalışıyor";
                    renk = YESIL;
                    ayrinti = (sunucu.KisiSayisi > 0 ? "Odada " + sunucu.KisiSayisi + " kişi" : sunucu.KisiSayisi == 0 ? "Oda boş" : "Oda bilgisi alınamadı")
                        + " · " + sunucu.SureMetni() + " açık";
                    break;
                case SunucuHali.Baslatiliyor:
                    durum = "● Başlatılıyor…";
                    renk = TURUNCU;
                    break;
                case SunucuHali.Hata:
                    durum = "● Hata";
                    renk = KIRMIZI;
                    ayrinti = sunucu.HataMetni;
                    break;
                default:
                    durum = "● Kapalı";
                    renk = KIRMIZI;
                    break;
            }
            durumSatiri.Text = durum;
            durumSatiri.ForeColor = h == SunucuHali.Calisiyor ? Color.FromArgb(20, 150, 80) : h == SunucuHali.Baslatiliyor ? Color.FromArgb(200, 120, 0) : Color.FromArgb(210, 50, 55);
            ayrintiSatiri.Text = ayrinti.Length > 60 ? ayrinti.Substring(0, 60) + "…" : ayrinti;
            ayrintiSatiri.Visible = ayrinti.Length > 0;
            bool acik = h == SunucuHali.Calisiyor || h == SunucuHali.Baslatiliyor;
            baslatMenu.Enabled = !acik;
            durdurMenu.Enabled = acik;
            yenidenMenu.Enabled = acik;
            var ipucu = "Daltoncycles: " + durum.TrimStart('●', ' ') + (h == SunucuHali.Calisiyor && sunucu.KisiSayisi >= 0 ? " · " + sunucu.KisiSayisi + " kişi" : "");
            simge.Text = ipucu.Length > 63 ? ipucu.Substring(0, 63) : ipucu;
            var eski = simge.Icon;
            simge.Icon = IkonCiz(renk);
            eski?.Dispose();
        }

        /// <summary>Sari D logosu, sag altta durum noktasi.</summary>
        public static Icon IkonCiz(Color nokta)
        {
            var b = new Bitmap(32, 32);
            using (var g = Graphics.FromImage(b))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
                using (var yol = Yuvarlak(new Rectangle(0, 0, 31, 31), 7))
                using (var f = new SolidBrush(SARI)) g.FillPath(f, yol);
                using (var yazi = new Font("Segoe UI", 17f, FontStyle.Bold, GraphicsUnit.Pixel))
                using (var f = new SolidBrush(Color.FromArgb(14, 15, 20)))
                {
                    var bicim = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center };
                    g.DrawString("D", yazi, f, new RectangleF(0, 0, 28, 31), bicim);
                }
                using (var f = new SolidBrush(Color.FromArgb(14, 15, 20))) g.FillEllipse(f, 17, 17, 15, 15);
                using (var f = new SolidBrush(nokta)) g.FillEllipse(f, 19, 19, 11, 11);
            }
            var ikon = Icon.FromHandle(b.GetHicon());
            return ikon;
        }

        static GraphicsPath Yuvarlak(Rectangle r, int k)
        {
            var y = new GraphicsPath();
            y.AddArc(r.X, r.Y, k * 2, k * 2, 180, 90);
            y.AddArc(r.Right - k * 2, r.Y, k * 2, k * 2, 270, 90);
            y.AddArc(r.Right - k * 2, r.Bottom - k * 2, k * 2, k * 2, 0, 90);
            y.AddArc(r.X, r.Bottom - k * 2, k * 2, k * 2, 90, 90);
            y.CloseFigure();
            return y;
        }

        public void AdresleriYenile()
        {
            Task.Run(() =>
            {
                bool degisti = sunucu.AdresleriYenile();
                arayuz.BeginInvoke((Action)(() =>
                {
                    AdresGoster();
                    if (degisti)
                        simge.ShowBalloonTip(10000, "Daltoncycles: dış IP değişti",
                            "Yeni telefon adresi: " + sunucu.TelefonAdresi + "\nTelefonlara bildirmek için sağ tık → Yardım.", ToolTipIcon.Warning);
                }));
            });
        }

        public void AdresGoster()
        {
            adresMenu.Text = sunucu.TelefonAdresi != null ? "Telefon adresi: " + sunucu.TelefonAdresi + "  (kopyala)" : "Telefon adresi: internet yok";
            adresUyariMenu.Visible = sunucu.AdresUyusmuyor;
            if (sunucu.AdresUyusmuyor) adresUyariMenu.ToolTipText = "Telefonlar şu adresi kullanıyor: " + sunucu.TelefonlarinAdresi;
        }

        void AdresKopyala()
        {
            if (sunucu.TelefonAdresi == null) return;
            try
            {
                Clipboard.SetText(sunucu.TelefonAdresi);
                simge.ShowBalloonTip(2000, "Daltoncycles Sunucu", "Kopyalandı: " + sunucu.TelefonAdresi, ToolTipIcon.Info);
            }
            catch { }
        }

        void AdresDosyasiniAc()
        {
            AdresKopyala();
            try { Process.Start(Sunucu.ADRES_DUZENLE); } catch { }
        }

        void Yardim()
        {
            MessageBox.Show(
                "SUNUCUYU BAŞKA YERE KURMAK\n\n" +
                "1) Bu klasörü (Daltoncycles-Sunucu) olduğu gibi yeni bilgisayara kopyala.\n" +
                "    ayar.yaml aynı kalmalı, yoksa telefonlardaki davetler çalışmaz.\n\n" +
                "2) Yeni yerin modeminde şu portları o bilgisayara yönlendir:\n" +
                "    7880 TCP,  7881 TCP,  7882 UDP\n\n" +
                "3) DaltoncyclesSunucu.exe'yi aç. Sağ tık menüsündeki \"Telefon adresi\" yeni adrestir.\n\n" +
                "4) Telefonlara bildir: menüdeki uyarıya ya da aşağıdaki adrese tıkla, açılan GitHub\n" +
                "    sayfasında kalem simgesine bas, adresi yenisiyle değiştir, \"Commit changes\" de.\n" +
                "    " + Sunucu.ADRES_DUZENLE + "\n\n" +
                "5) Birkaç dakika içinde bütün telefonlar yeni adrese bağlanır.\n" +
                "    Davetleri yeniden göndermen gerekmez.\n\n" +
                "Not: Sabit IP yoksa (ev interneti gibi) IP zamanla değişir. Bu program değişince\n" +
                "uyarır; o zaman 4. adımı tekrar yap.",
                "Daltoncycles Sunucu — Yardım", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }

        void DurdurSor()
        {
            var kisi = sunucu.KisiSayisi > 0 ? "\n\nŞu an odada " + sunucu.KisiSayisi + " kişi var, bağlantıları kopacak." : "";
            if (MessageBox.Show("Sunucu durdurulsun mu?" + kisi, "Daltoncycles Sunucu", MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes)
                Task.Run(() => sunucu.Durdur());
        }

        void CikisSor()
        {
            if (MessageBox.Show("Program kapanınca sunucu da durur. Kapatılsın mı?", "Daltoncycles Sunucu",
                    MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            zamanlayici.Stop();
            sunucu.Durdur();
            simge.Visible = false;
            ExitThread();
        }

        void KayitlariAc()
        {
            if (!File.Exists(sunucu.KayitYolu)) File.WriteAllText(sunucu.KayitYolu, "");
            Process.Start("notepad.exe", "\"" + sunucu.KayitYolu + "\"");
        }

        public static bool OtomatikMi()
        {
            using (var k = Registry.CurrentUser.OpenSubKey(CALISTIR_ANAHTARI)) return k?.GetValue(CALISTIR_ADI) != null;
        }

        public static void OtomatikAyarla(bool acik)
        {
            using (var k = Registry.CurrentUser.CreateSubKey(CALISTIR_ANAHTARI))
            {
                if (acik) k.SetValue(CALISTIR_ADI, "\"" + Application.ExecutablePath + "\"");
                else k.DeleteValue(CALISTIR_ADI, false);
            }
        }

        void OtomatikDegistir()
        {
            OtomatikAyarla(!OtomatikMi());
            otomatikMenu.Checked = OtomatikMi();
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing) { zamanlayici.Dispose(); adresZamanlayici.Dispose(); simge.Dispose(); menu.Dispose(); }
            base.Dispose(disposing);
        }
    }
}
