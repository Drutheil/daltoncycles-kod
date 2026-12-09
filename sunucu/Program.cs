using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace DaltoncyclesSunucu
{
    static class Program
    {
        [STAThread]
        static int Main(string[] args)
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            var klasor = AppDomain.CurrentDomain.BaseDirectory;
            if (args.Length > 0 && args[0] == "--deneme") return Deneme.Calistir(klasor);

            using (var tek = new Mutex(true, "DaltoncyclesSunucuTekKopya", out bool yeni))
            {
                if (!yeni)
                {
                    MessageBox.Show("Daltoncycles Sunucu zaten çalışıyor.\nSaatin yanındaki sarı D simgesine sağ tıkla.",
                        "Daltoncycles Sunucu", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }
                // Ilk acilista Windows ile baslamayi ac: sunucu bilgisayari icin dogal olan bu.
                var isaret = Path.Combine(klasor, ".ilk-acilis");
                bool ilk = !File.Exists(isaret);
                if (ilk)
                {
                    try { Tepsi.OtomatikAyarla(true); File.WriteAllText(isaret, DateTime.Now.ToString()); } catch { }
                }
                var t = new Tepsi(klasor);
                if (ilk)
                    t.simge.ShowBalloonTip(6000, "Daltoncycles Sunucu",
                        "Sunucu başlatıldı. Simge saatin yanında; sağ tıklayıp yönetebilirsin. Windows açılınca kendiliğinden başlayacak.",
                        ToolTipIcon.Info);
                Application.Run(t);
            }
            return 0;
        }
    }

    /// <summary>Derleme makinesinde otomatik deneme: baslat, olc, coktur, yeniden baslat, durdur.</summary>
    static class Deneme
    {
        static StringBuilder rapor = new StringBuilder();

        static void Not(string s) { rapor.AppendLine(DateTime.Now.ToString("HH:mm:ss") + " " + s); }

        static bool Bekle(Func<bool> kosul, int saniye)
        {
            var son = DateTime.Now.AddSeconds(saniye);
            while (DateTime.Now < son)
            {
                Application.DoEvents();
                if (kosul()) return true;
                Thread.Sleep(300);
            }
            return false;
        }

        public static int Calistir(string klasor)
        {
            bool basarili = true;
            void Kontrol(bool ok, string ne) { Not((ok ? "TAMAM  " : "HATA   ") + ne); if (!ok) basarili = false; }
            Tepsi t = null;
            try
            {
                t = new Tepsi(klasor, sunucuyuBaslat: false);
                var s = t.sunucu;
                Kontrol(s.AnahtarOku(out var a, out var g) && a.Length > 0 && g.Length > 0, "ayar.yaml anahtarı okundu");
                Kontrol(s.Baslat() == null, "sunucu başlatıldı");
                Kontrol(Bekle(() => s.CevapVeriyor(), 30), "sunucu cevap veriyor");
                s.Yokla();
                Kontrol(s.Hal == SunucuHali.Calisiyor, "durum: çalışıyor");
                Kontrol(s.OdadakiKisi() == 0, "oda kişi sayısı okundu (boş)");

                // Cokme: surec disaridan oldurulur, kendiliginden geri gelmeli
                foreach (var p in Process.GetProcessesByName("livekit-server")) p.Kill();
                Kontrol(Bekle(() => !s.CevapVeriyor(), 10), "sunucu öldürüldü");
                Kontrol(Bekle(() => s.CevapVeriyor(), 40), "sunucu kendiliğinden yeniden başladı");

                Kontrol(s.YenidenBaslat() == null && Bekle(() => s.CevapVeriyor(), 30), "yeniden başlat çalışıyor");
                s.Yokla();
                t.Yenile();
                s.AdresleriYenile();
                Kontrol(s.DisIp != null, "dış IP öğrenildi");
                Kontrol(s.TelefonlarinAdresi != null && s.TelefonlarinAdresi.StartsWith("ws://"), "telefonların adresi okundu: " + s.TelefonlarinAdresi);
                t.AdresGoster();
                MenuResmi(t, Path.Combine(klasor, "menu.png"));
                using (var b = Tepsi.IkonCiz(Tepsi.YESIL).ToBitmap()) b.Save(Path.Combine(klasor, "simge.png"));

                s.Durdur();
                Kontrol(Bekle(() => !s.CevapVeriyor(), 10), "sunucu durduruldu");
                Kontrol(s.Hal == SunucuHali.Kapali, "durum: kapalı");
                Kontrol(File.Exists(s.KayitYolu) && new FileInfo(s.KayitYolu).Length > 0, "kayıt dosyası yazıldı");

                // Otomatik baslatma ac/kapa
                bool once = Tepsi.OtomatikMi();
                Tepsi.OtomatikAyarla(true);
                Kontrol(Tepsi.OtomatikMi(), "Windows ile başlatma açıldı");
                Tepsi.OtomatikAyarla(once);
            }
            catch (Exception e)
            {
                Not("HATA   istisna: " + e);
                basarili = false;
            }
            finally
            {
                try { t?.sunucu.Durdur(); t?.simge.Dispose(); } catch { }
            }
            Not(basarili ? "SONUC: BASARILI" : "SONUC: BASARISIZ");
            File.WriteAllText(Path.Combine(klasor, "deneme.txt"), rapor.ToString(), Encoding.UTF8);
            return basarili ? 0 : 1;
        }

        static void MenuResmi(Tepsi t, string yol)
        {
            try
            {
                var m = t.menu;
                m.Show(new Point(100, 100));
                Application.DoEvents();
                Thread.Sleep(300);
                Application.DoEvents();
                using (var b = new Bitmap(Math.Max(1, m.Width), Math.Max(1, m.Height)))
                {
                    m.DrawToBitmap(b, new Rectangle(0, 0, b.Width, b.Height));
                    b.Save(yol);
                }
                m.Close();
                Not("TAMAM  menü resmi: " + m.Width + "x" + m.Height);
            }
            catch (Exception e) { Not("BILGI  menü resmi alınamadı: " + e.Message); }
        }
    }
}
