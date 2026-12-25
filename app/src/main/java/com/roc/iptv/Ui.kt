package com.roc.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Colours of the design: night blue to purple to plum, glassy panels, gold for "now". */
object C {
    val bgTop = Color(0xFF151A33)
    val bgMid = Color(0xFF2C2350)
    val bgEnd = Color(0xFF5B2A5E)
    val panel = Color(0x8C1B1D3A)
    val row = Color(0x2EFFFFFF)
    val rowLine = Color(0x1FFFFFFF)
    val focus = Color(0x40FFFFFF)
    val focusLine = Color(0xCCE9E4FF)
    val text = Color(0xFFF2F1FA)
    val dim = Color(0xFFB4B0CC)
    val gold = Color(0xFFFFB547)
    val accent = Color(0xFF6C3BD1)
    val accent2 = Color(0xFF9A48C8)
    val live = Color(0xFFFF3D6E)
}

/** One line of a list (category, channel …): lighter and outlined when the remote is on it. */
@Composable
fun TvRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    height: Dp = 46.dp,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
    content: @Composable RowScope.(focused: Boolean) -> Unit,
) {
    var f by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().height(height).padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (f) C.focus else if (selected) C.row else Color(0x14FFFFFF))
            .border(if (f) 1.5.dp else if (selected) 1.dp else 0.dp, if (f) C.focusLine else if (selected) Color(0x66FFFFFF) else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { val n = it.isFocused; if (n && !f) onFocus(); f = n }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content(f) }
}

/** Purple pill button (Catch Up, Add to Favorite, …). */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, strong: Boolean = true, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .background(if (strong) Brush.horizontalGradient(listOf(C.accent, C.accent2)) else Brush.horizontalGradient(listOf(Color(0x33FFFFFF), Color(0x33FFFFFF))))
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x55FFFFFF), RoundedCornerShape(8.dp))
            .onFocusChanged { f = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
fun T(s: String, size: Int = 13, color: Color = C.text, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, lines: Int = 1) =
    Text(s, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** The Roc logo (the play mark of the app icon + name). */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.roc_logo_h), null, modifier.height(30.dp))
}

@Composable
fun LiveDot() = Box(Modifier.size(7.dp).clip(CircleShape).background(C.live))

/** Words of the app in the TV's language (Albanian, English, French). */
object L {
    private val lang = Locale.getDefault().language
    private val sq = mapOf(
        "home" to "Kryefaqja", "live" to "Live", "movies" to "Filma", "series" to "Seriale", "search" to "Kërko…", "recent" to "Shikuar së fundi",
        "all" to "Të gjitha", "fav" to "Të preferuarat", "catchup" to "Catch Up", "addFav" to "Shto te të preferuarat", "remFav" to "Hiq nga të preferuarat",
        "loading" to "Duke ngarkuar…", "noEpg" to "Nuk ka program TV", "play" to "Luaj", "resume" to "Vazhdo", "season" to "Sezoni", "episode" to "Episodi",
        "settings" to "Cilësimet", "playlists" to "Abonimet", "add" to "Shto abonim", "name" to "Emri", "server" to "Serveri (http://…)", "user" to "Përdoruesi",
        "pass" to "Fjalëkalimi", "m3uUrl" to "Linku M3U", "portal" to "Adresa e portalit", "mac" to "Adresa MAC", "save" to "Ruaj dhe hyr", "use" to "Përdor",
        "remove" to "Fshi", "edit" to "Ndrysho", "editTitle" to "Ndrysho abonimin", "buffer" to "Ngarkesa para luajtjes", "fast" to "E shpejtë", "normal" to "Normale", "stable" to "E qëndrueshme",
        "deviceMac" to "MAC i kësaj pajisjeje", "error" to "Nuk hapet", "retry" to "Provo përsëri", "back" to "Mbrapa", "expires" to "Skadon",
        "welcome" to "Mirë se vjen në Roc IPTV", "onlyPlayer" to "Roc IPTV është vetëm player: shto abonimin tënd.", "checking" to "Po kontrollohet…",
        "loginFail" to "Abonimi nuk u hap. Kontrollo të dhënat.", "continue" to "Vazhdo shikimin", "channels" to "kanale", "items" to "tituj", "noResults" to "Asnjë rezultat",
        "archive" to "Arkivi", "now" to "Tani",
        "morning" to "Mirëmëngjes", "day" to "Mirëdita", "evening" to "Mirëmbrëma", "fullScreen" to "Ekran i plotë", "changeSub" to "Ndrysho abonimin",
        "expiresIn" to "Abonimi skadon pas", "days" to "ditë", "subscription" to "Abonimi", "next" to "Më pas", "liveTv" to "Live TV",
        "hintOk" to "Luaj / ekran i plotë", "hintLr" to "Kanalet", "hintUp" to "Kategoritë", "hintMenu" to "Të preferuarat", "catchupDays" to "CATCH UP %d DITË",
        "playing" to "Duke luajtur", "intro" to "Intro në hapje", "nChannels" to "kanale", "codeTitle" to "Kodi i aktivizimit", "activate" to "Aktivizo", "codeOk" to "U aktivizua! Faleminderit.", "codeUsed" to "Ky kod është përdorur më parë.", "codeBad" to "Ky kod nuk ekziston.", "codeErr" to "Kodi nuk u pranua", "free" to "Falas", "freeTitle" to "Kanale, filma e seriale falas", "freeText" to "Të ligjshme dhe pa abonim: kanalet publike të shtetit, filma dhe seriale të vjetra pa të drejta autori.", "scanQr" to "Skano kodin me telefon për të shtuar abonimin nga telefoni.", "lockTitle" to "Periudha e provës mbaroi", "lockText" to "Ky TV nuk është aktivizuar. Jepi shitësit MAC-un më poshtë që ta aktivizojë.", "checkAgain" to "Kontrollo përsëri", "trialLeft" to "Provë falas: %d ditë", "activeUntil" to "Aktiv deri më %s", "signal" to "Sinjali:", "sigGood" to "i fortë", "sigMid" to "mesatar", "sigLow" to "i dobët", "nMovies" to "filma", "nSeries" to "seriale", "on" to "Po", "off" to "Jo", "pastShows" to "Programet e kaluara", "refreshing" to "Po rifreskohet…", "updTitle" to "Përditësim i ri", "updText" to "Ka dalë një version i ri i Roc IPTV (build %d). Përditësohet sipër këtij, pa e fshirë aplikacionin: abonimet dhe të preferuarat mbeten.", "updNow" to "Përditëso tani", "updLater" to "Më vonë", "updDl" to "Po shkarkohet…", "updReady" to "Gati për instalim", "updInstall" to "Instalo", "updFail" to "Shkarkimi nuk u bë. Provo përsëri.", "subs" to "Titrat", "subsOff" to "Pa titra", "subsNone" to "Ky film nuk ka titra që mund të zgjidhen.", "updPerm" to "Lejo \"Instalo aplikacione të panjohura\" për Roc IPTV, pastaj shtyp Instalo.",
    )
    private val en = mapOf(
        "home" to "Home", "live" to "Live", "movies" to "Movies", "series" to "Series", "search" to "Search…", "recent" to "Recently Viewed",
        "all" to "All", "fav" to "Favorite", "catchup" to "Catch Up", "addFav" to "Add to Favorite", "remFav" to "Remove Favorite",
        "loading" to "Loading…", "noEpg" to "No TV guide", "play" to "Play", "resume" to "Resume", "season" to "Season", "episode" to "Episode",
        "settings" to "Settings", "playlists" to "Playlists", "add" to "Add playlist", "name" to "Name", "server" to "Server (http://…)", "user" to "Username",
        "pass" to "Password", "m3uUrl" to "M3U link", "portal" to "Portal address", "mac" to "MAC address", "save" to "Save and log in", "use" to "Use",
        "remove" to "Delete", "edit" to "Edit", "editTitle" to "Edit playlist", "buffer" to "Buffer before playing", "fast" to "Fast", "normal" to "Normal", "stable" to "Stable",
        "deviceMac" to "This device's MAC", "error" to "Cannot open", "retry" to "Retry", "back" to "Back", "expires" to "Expires",
        "welcome" to "Welcome to Roc IPTV", "onlyPlayer" to "Roc IPTV is only a player: add your own subscription.", "checking" to "Checking…",
        "loginFail" to "The subscription did not open. Check the details.", "continue" to "Continue watching", "channels" to "channels", "items" to "titles", "noResults" to "No results",
        "archive" to "Archive", "now" to "Now",
        "morning" to "Good morning", "day" to "Good afternoon", "evening" to "Good evening", "fullScreen" to "Full screen", "changeSub" to "Change playlist",
        "expiresIn" to "Subscription expires in", "days" to "days", "subscription" to "Playlist", "next" to "Next", "liveTv" to "Live TV",
        "hintOk" to "Play / full screen", "hintLr" to "Channels", "hintUp" to "Categories", "hintMenu" to "Favorites", "catchupDays" to "CATCH UP %d DAYS",
        "playing" to "Playing", "intro" to "Intro at start", "nChannels" to "channels", "codeTitle" to "Activation code", "activate" to "Activate", "codeOk" to "Activated! Thank you.", "codeUsed" to "This code was already used.", "codeBad" to "This code does not exist.", "codeErr" to "The code was not accepted", "free" to "Free", "freeTitle" to "Free channels, films and series", "freeText" to "Legal and without subscription: public channels of the country, old public-domain films and shows.", "scanQr" to "Scan the code with your phone to add your playlist from the phone.", "lockTitle" to "The free trial has ended", "lockText" to "This TV is not activated. Give the MAC below to your seller to activate it.", "checkAgain" to "Check again", "trialLeft" to "Free trial: %d days", "activeUntil" to "Active until %s", "signal" to "Signal:", "sigGood" to "strong", "sigMid" to "medium", "sigLow" to "weak", "nMovies" to "movies", "nSeries" to "series", "on" to "On", "off" to "Off", "pastShows" to "Past programmes", "refreshing" to "Refreshing…", "updTitle" to "New update", "updText" to "A new version of Roc IPTV is out (build %d). It installs over this one without deleting the app: your playlists and favorites stay.", "updNow" to "Update now", "updLater" to "Later", "updDl" to "Downloading…", "updReady" to "Ready to install", "updInstall" to "Install", "updFail" to "The download failed. Try again.", "subs" to "Subtitles", "subsOff" to "Off", "subsNone" to "This film has no subtitles to choose.", "updPerm" to "Allow \"Install unknown apps\" for Roc IPTV, then press Install.",
    )
    private val fr = en + mapOf(
        "home" to "Accueil", "movies" to "Films", "series" to "Séries", "search" to "Rechercher…", "recent" to "Vus récemment", "all" to "Tous",
        "fav" to "Favoris", "addFav" to "Ajouter aux favoris", "remFav" to "Retirer des favoris", "loading" to "Chargement…", "play" to "Lire",
        "resume" to "Reprendre", "season" to "Saison", "settings" to "Paramètres", "add" to "Ajouter un abonnement", "save" to "Enregistrer", "edit" to "Modifier", "editTitle" to "Modifier l'abonnement", "remove" to "Supprimer",
        "retry" to "Réessayer", "back" to "Retour", "continue" to "Continuer", "noResults" to "Aucun résultat", "now" to "Maintenant",
        "expires" to "Expire", "morning" to "Bonjour", "day" to "Bonjour", "evening" to "Bonsoir", "fullScreen" to "Plein écran", "changeSub" to "Changer d'abonnement",
        "expiresIn" to "L'abonnement expire dans", "days" to "jours", "subscription" to "Abonnement", "next" to "Ensuite", "hintMenu" to "Favoris",
        "playing" to "En lecture", "intro" to "Intro au démarrage", "nChannels" to "chaînes", "codeTitle" to "Code d'activation", "activate" to "Activer", "codeOk" to "Activé ! Merci.", "codeUsed" to "Ce code a déjà été utilisé.", "codeBad" to "Ce code n'existe pas.", "codeErr" to "Le code n'a pas été accepté", "free" to "Gratuit", "freeTitle" to "Chaînes, films et séries gratuits", "freeText" to "Légal et sans abonnement : chaînes publiques du pays, vieux films et séries libres de droits.", "scanQr" to "Scannez le code avec votre téléphone pour ajouter votre abonnement.", "lockTitle" to "L'essai gratuit est terminé", "lockText" to "Cette TV n'est pas activée. Donnez le MAC ci-dessous à votre revendeur pour l'activer.", "checkAgain" to "Vérifier à nouveau", "trialLeft" to "Essai gratuit : %d jours", "activeUntil" to "Actif jusqu'au %s", "checking" to "Vérification…", "signal" to "Signal :", "sigGood" to "fort", "sigMid" to "moyen", "sigLow" to "faible", "nMovies" to "films", "nSeries" to "séries", "on" to "Oui", "off" to "Non", "pastShows" to "Programmes passés", "hintLr" to "Chaînes", "hintUp" to "Catégories", "catchupDays" to "REPLAY %d JOURS", "updTitle" to "Nouvelle mise à jour", "updText" to "Une nouvelle version de Roc IPTV est disponible (build %d). Elle s'installe par-dessus, sans supprimer l'application : vos abonnements et favoris restent.", "updNow" to "Mettre à jour", "updLater" to "Plus tard", "updDl" to "Téléchargement…", "updReady" to "Prêt à installer", "updInstall" to "Installer", "updFail" to "Le téléchargement a échoué. Réessayez.", "subs" to "Sous-titres", "subsOff" to "Aucun", "subsNone" to "Ce film n'a pas de sous-titres à choisir.", "updPerm" to "Autorisez « Installer des applis inconnues » pour Roc IPTV, puis appuyez sur Installer.",
    )
    private val map = when (lang) { "sq" -> sq; "fr" -> fr; else -> en }
    operator fun get(k: String) = map[k] ?: en[k] ?: k
}
