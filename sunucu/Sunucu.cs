using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;

namespace DaltoncyclesSunucu
{
    public enum SunucuHali { Kapali, Baslatiliyor, Calisiyor, Hata }

    /// <summary>livekit-server.exe'yi yonetir: baslat, durdur, izle, cokerse yeniden baslat.</summary>
    public class Sunucu
    {
        public const string ODA = "daltoncycles";
        public readonly string Klasor;
        public string ExeYolu => Path.Combine(Klasor, "livekit-server.exe");
        public string AyarYolu => Path.Combine(Klasor, "ayar.yaml");
        public string KayitYolu => Path.Combine(Klasor, "sunucu.log");
        public int Port = 7880;

        public SunucuHali Hal { get; private set; } = SunucuHali.Kapali;
        public string HataMetni { get; private set; } = "";
        public DateTime BaslamaZamani { get; private set; }
        public int KisiSayisi { get; private set; } = -1;
        public event Action<SunucuHali, string> HalDegisti;

        private Process islem;
        private bool bilerekDurduruldu;
        private readonly object kilit = new object();
        private readonly List<DateTime> yenidenBaslatmalar = new List<DateTime>();
        private StreamWriter kayit;

        public Sunucu(string klasor) { Klasor = klasor; }

        // ---------- Ayar dosyasi ----------

        /// <summary>ayar.yaml icindeki "keys:" altindaki ilk anahtar ve gizli anahtar.</summary>
        public bool AnahtarOku(out string anahtar, out string gizli)
        {
            anahtar = gizli = null;
            if (!File.Exists(AyarYolu)) return false;
            var satirlar = File.ReadAllLines(AyarYolu);
            for (int i = 0; i < satirlar.Length; i++)
            {
                if (satirlar[i].TrimEnd() == "keys:")
                {
                    for (int j = i + 1; j < satirlar.Length; j++)
                    {
                        var m = Regex.Match(satirlar[j], @"^\s+([^\s:#]+)\s*:\s*(\S+)\s*$");
                        if (m.Success) { anahtar = m.Groups[1].Value; gizli = m.Groups[2].Value.Trim('"', '\''); return true; }
                        if (satirlar[j].Length > 0 && !char.IsWhiteSpace(satirlar[j][0])) break;
                    }
                }
            }
            return false;
        }

        public int PortOku()
        {
            if (!File.Exists(AyarYolu)) return 7880;
            foreach (var s in File.ReadAllLines(AyarYolu))
            {
                var m = Regex.Match(s, @"^port:\s*(\d+)");
                if (m.Success) return int.Parse(m.Groups[1].Value);
            }
            return 7880;
        }

        // ---------- Calistirma ----------

        public string Baslat()
        {
            lock (kilit)
            {
                if (islem != null && !islem.HasExited) return null;
                if (!File.Exists(ExeYolu)) return Hataya("livekit-server.exe bulunamadı (programla aynı klasörde olmalı)");
                if (!File.Exists(AyarYolu)) return Hataya("ayar.yaml bulunamadı (programla aynı klasörde olmalı)");
                Port = PortOku();
                EskileriKapat();
                KayitAc();
                bilerekDurduruldu = false;
                var bilgi = new ProcessStartInfo(ExeYolu, "--config \"" + AyarYolu + "\"")
                {
                    WorkingDirectory = Klasor,
                    UseShellExecute = false,
                    CreateNoWindow = true,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    StandardOutputEncoding = Encoding.UTF8,
                    StandardErrorEncoding = Encoding.UTF8,
                };
                var p = new Process { StartInfo = bilgi, EnableRaisingEvents = true };
                p.OutputDataReceived += (s, e) => Yaz(e.Data);
                p.ErrorDataReceived += (s, e) => Yaz(e.Data);
                p.Exited += (s, e) => Kapandi(p);
                try { p.Start(); }
                catch (Exception e) { return Hataya("Başlatılamadı: " + e.Message); }
                p.BeginOutputReadLine();
                p.BeginErrorReadLine();
                islem = p;
                BaslamaZamani = DateTime.Now;
                KisiSayisi = -1;
                Degistir(SunucuHali.Baslatiliyor, "");
                Yaz("---- Daltoncycles Sunucu: başlatıldı " + DateTime.Now + " ----");
                return null;
            }
        }

        public void Durdur()
        {
            Process p;
            lock (kilit)
            {
                bilerekDurduruldu = true;
                p = islem;
                islem = null;
            }
            if (p != null)
            {
                try { if (!p.HasExited) { p.Kill(); p.WaitForExit(5000); } } catch { }
            }
            Yaz("---- Daltoncycles Sunucu: durduruldu " + DateTime.Now + " ----");
            KisiSayisi = -1;
            Degistir(SunucuHali.Kapali, "");
        }

        public string YenidenBaslat()
        {
            Durdur();
            Thread.Sleep(1000);
            return Baslat();
        }

        /// <summary>Elle BASLAT.bat ile acilmis eski sunucular portu tutmasin.</summary>
        private void EskileriKapat()
        {
            foreach (var p in Process.GetProcessesByName("livekit-server"))
            {
                try { p.Kill(); p.WaitForExit(5000); } catch { }
            }
        }

        private void Kapandi(Process p)
        {
            bool yenidenDene;
            lock (kilit)
            {
                if (p != islem) return; // eski ya da bilerek kapatilan surec
                islem = null;
                yenidenDene = !bilerekDurduruldu;
            }
            int kod = -1;
            try { kod = p.ExitCode; } catch { }
            Yaz("---- Sunucu beklenmedik şekilde kapandı (kod " + kod + ") " + DateTime.Now + " ----");
            if (!yenidenDene) return;
            // 5 dakikada 5'ten fazla cokerse dur: ayar hatasi vardir.
            yenidenBaslatmalar.RemoveAll(t => (DateTime.Now - t).TotalMinutes > 5);
            if (yenidenBaslatmalar.Count >= 5)
            {
                Hataya("Sunucu sürekli kapanıyor. Kayıtlara bak (sağ tık → Kayıtları aç).");
                return;
            }
            yenidenBaslatmalar.Add(DateTime.Now);
            Degistir(SunucuHali.Baslatiliyor, "Sunucu kapandı, yeniden başlatılıyor");
            new Thread(() => { Thread.Sleep(3000); if (!bilerekDurduruldu) Baslat(); }) { IsBackground = true }.Start();
        }

        // ---------- Saglik ----------

        public bool CevapVeriyor()
        {
            try
            {
                var r = (HttpWebRequest)WebRequest.Create("http://127.0.0.1:" + Port + "/");
                r.Timeout = 3000;
                using (var c = (HttpWebResponse)r.GetResponse()) return (int)c.StatusCode == 200;
            }
            catch { return false; }
        }

        /// <summary>Her birkac saniyede cagrilir: hali ve odadaki kisi sayisini gunceller.</summary>
        public void Yokla()
        {
            bool calisiyor;
            lock (kilit) calisiyor = islem != null && !islem.HasExited;
            if (!calisiyor) return;
            if (CevapVeriyor())
            {
                KisiSayisi = OdadakiKisi();
                if (Hal != SunucuHali.Calisiyor) Degistir(SunucuHali.Calisiyor, "");
            }
            else if (Hal == SunucuHali.Calisiyor && (DateTime.Now - BaslamaZamani).TotalSeconds > 20)
            {
                Degistir(SunucuHali.Baslatiliyor, "Sunucu cevap vermiyor");
            }
        }

        public int OdadakiKisi()
        {
            if (!AnahtarOku(out var anahtar, out var gizli)) return -1;
            try
            {
                var jeton = Jeton.Uret(anahtar, gizli, "tepsi", ODA);
                var r = (HttpWebRequest)WebRequest.Create("http://127.0.0.1:" + Port + "/twirp/livekit.RoomService/ListParticipants");
                r.Method = "POST";
                r.Timeout = 3000;
                r.ContentType = "application/json";
                r.Headers["Authorization"] = "Bearer " + jeton;
                var govde = Encoding.UTF8.GetBytes("{\"room\":\"" + ODA + "\"}");
                using (var s = r.GetRequestStream()) s.Write(govde, 0, govde.Length);
                using (var c = (HttpWebResponse)r.GetResponse())
                using (var o = new StreamReader(c.GetResponseStream()))
                    return Regex.Matches(o.ReadToEnd(), "\"identity\"\\s*:").Count;
            }
            catch (WebException e) when (e.Response is HttpWebResponse h && (int)h.StatusCode == 404) { return 0; }
            catch { return -1; }
        }

        // ---------- Dis adres ----------

        public const string ADRES_KAYNAGI = "https://raw.githubusercontent.com/Drutheil/daltoncycles-surum/main/sunucu.json";
        public const string ADRES_DUZENLE = "https://github.com/Drutheil/daltoncycles-surum/edit/main/sunucu.json";
        public string DisIp { get; private set; }
        public string TelefonlarinAdresi { get; private set; }
        public string TelefonAdresi => DisIp == null ? null : "ws://" + DisIp + ":" + Port;
        public bool AdresUyusmuyor => TelefonAdresi != null && TelefonlarinAdresi != null && TelefonAdresi != TelefonlarinAdresi;

        static string Indir(string url)
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            var r = (HttpWebRequest)WebRequest.Create(url);
            r.Timeout = 6000;
            r.UserAgent = "DaltoncyclesSunucu";
            using (var c = (HttpWebResponse)r.GetResponse())
            using (var o = new StreamReader(c.GetResponseStream())) return o.ReadToEnd();
        }

        /// <summary>Dis IP'yi ve telefonlarin kullandigi adresi (depodaki sunucu.json) okur. IP degistiyse true.</summary>
        public bool AdresleriYenile()
        {
            bool degisti = false;
            try
            {
                var ip = Indir("https://api.ipify.org").Trim();
                if (Regex.IsMatch(ip, @"^\d{1,3}(\.\d{1,3}){3}$"))
                {
                    var dosya = Path.Combine(Klasor, ".son-ip");
                    var eski = File.Exists(dosya) ? File.ReadAllText(dosya).Trim() : null;
                    if (eski != null && eski != ip) degisti = true;
                    if (eski != ip) File.WriteAllText(dosya, ip);
                    DisIp = ip;
                }
            }
            catch { }
            try
            {
                var m = Regex.Match(Indir(ADRES_KAYNAGI + "?t=" + DateTime.Now.Ticks), "\"adres\"\\s*:\\s*\"([^\"]+)\"");
                if (m.Success) TelefonlarinAdresi = m.Groups[1].Value.Trim();
            }
            catch { }
            return degisti;
        }

        public string SureMetni()
        {
            var t = DateTime.Now - BaslamaZamani;
            if (t.TotalHours >= 24) return (int)t.TotalDays + " gün " + t.Hours + " sa";
            if (t.TotalMinutes >= 60) return (int)t.TotalHours + " sa " + t.Minutes + " dk";
            return Math.Max(0, (int)t.TotalMinutes) + " dk";
        }

        // ---------- Kayit ----------

        private void KayitAc()
        {
            try
            {
                if (kayit != null) return;
                if (File.Exists(KayitYolu) && new FileInfo(KayitYolu).Length > 5_000_000)
                {
                    File.Copy(KayitYolu, KayitYolu + ".eski", true);
                    File.Delete(KayitYolu);
                }
                var fs = new FileStream(KayitYolu, FileMode.Append, FileAccess.Write, FileShare.ReadWrite);
                kayit = new StreamWriter(fs, new UTF8Encoding(false)) { AutoFlush = true };
            }
            catch { kayit = null; }
        }

        private void Yaz(string satir)
        {
            if (satir == null) return;
            try { lock (kilit) kayit?.WriteLine(satir); } catch { }
        }

        private string Hataya(string m)
        {
            HataMetni = m;
            Degistir(SunucuHali.Hata, m);
            return m;
        }

        private void Degistir(SunucuHali h, string mesaj)
        {
            Hal = h;
            if (h != SunucuHali.Hata) HataMetni = "";
            HalDegisti?.Invoke(h, mesaj);
        }
    }

    /// <summary>LiveKit yonetim jetonu (HS256 JWT).</summary>
    public static class Jeton
    {
        static string B64(byte[] b) => Convert.ToBase64String(b).TrimEnd('=').Replace('+', '-').Replace('/', '_');

        public static string Uret(string anahtar, string gizli, string kimlik, string oda)
        {
            long simdi = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            string bas = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
            string govde = "{\"iss\":\"" + anahtar + "\",\"sub\":\"" + kimlik + "\",\"nbf\":" + (simdi - 60) +
                ",\"exp\":" + (simdi + 600) + ",\"video\":{\"room\":\"" + oda + "\",\"roomAdmin\":true,\"roomList\":true}}";
            string veri = B64(Encoding.UTF8.GetBytes(bas)) + "." + B64(Encoding.UTF8.GetBytes(govde));
            using (var h = new HMACSHA256(Encoding.UTF8.GetBytes(gizli)))
                return veri + "." + B64(h.ComputeHash(Encoding.UTF8.GetBytes(veri)));
        }
    }
}
