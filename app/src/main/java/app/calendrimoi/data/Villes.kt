package app.calendrimoi.data

/**
 * « de Lyon à Paris » : départ et lieu d'un coup. Les villes connues distinguent « Dentiste de Lyon à Paris »
 * de « Anniversaire de Paul à Nice ». Même liste et même logique que DomoTech sur l'ordinateur
 * (`bureau/assets/villes.txt`, `bureau/src/phrase.rs`) : à garder identiques.
 */
internal object Villes {
    /** Aussi des mots courants : en minuscules et seules (« à sens unique »), ce ne sont pas des lieux. */
    private val commonWords = setOf("sens", "orange", "vannes", "tours", "lourdes", "foix", "vienne", "menton", "moulins", "cognac")

    /** « l'équipe de Lyon à Paris », « Gare de Lyon à Paris », « Concert de Nancy à Paris » : pas un départ. */
    val notFrom = ("gare|place|porte|rue|avenue|quai|boulevard|aeroport|universite|mairie|hopital|chu|clinique|tribunal|stade|port|hotel|musee|theatre|opera|ville|region|equipe|agence|bureau|bureaux|" +
        "client|cliente|clients|collegue|collegues|amis|ami|amie|cousins|cousin|cousine|famille|groupe|match|club|maire|anniversaire|anniv|fete|mariage|bapteme|communion|enterrement|obseques|" +
        "concert|spectacle|conference|foire|salon|marathon").split("|").toSet()

    /** Avec un mot de voyage, tout nom propre est un départ, même un village inconnu. */
    const val TRIP = "train|tgv|ter|vol|avion|bus|car|bateau|ferry|trajet|route|voyage|deplacement|covoiturage|demenagement|livraison|aller|partir|depart|retour"

    private fun plain(s: String) = fold(s).replace('-', ' ').split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    private val known: Set<String> by lazy { LIST.split("|").map { plain(it) }.toSet() }

    private fun regexOf(l: List<String>) = l.joinToString("|", "(", ")") { it.replace(" ", "[ -]") }
    private val names: List<String> by lazy { (known + known.filter { it.startsWith("le ") }.map { it.removePrefix("le ") }).sortedWith(compareBy({ -it.length }, { it })) }
    /** Toutes les villes, les plus longues d'abord (« aix en provence » avant « aix ») ; « du Mans » : sans « le ». */
    val all: String by lazy { regexOf(names) }
    val sure: String by lazy { regexOf(names - commonWords) }

    fun isPlace(name: String): Boolean {
        val p = plain(name)
        val f = fold(name)
        return p in known || known.any { p.startsWith("$it ") } ||
            listOf("-sur-", "-en-", "-les-", "-le-", "-la-", "-de-", "-du-", "-sous-").any { it in f } ||
            listOf("saint-", "sainte-", "gare ", "aeroport ").any { f.startsWith(it) }
    }

    /** « du Mans » → « Le Mans » ; « aix en provence » → « Aix en Provence ». */
    fun placeName(prep: String, name: String): String {
        val small = setOf("en", "sur", "les", "lès", "le", "la", "de", "du", "sous", "d", "à")
        var first = true
        val out = if (name.any { it.isUpperCase() }) name else Regex("[^ '’-]+").replace(name) { m ->
            val keep = !first && m.value in small
            first = false
            if (keep) m.value else m.value.replaceFirstChar { it.uppercase() }
        }
        return if (plain(prep) in setOf("du", "au", "jusqu'au") && "le ${plain(name)}" in known) "Le $out" else out
    }

    private const val LIST = 
        "Paris|Marseille|Lyon|Toulouse|Nice|Nantes|Montpellier|Strasbourg|Bordeaux|Lille|Rennes|Reims|Toulon|Saint-Étienne|Le Havre|Grenoble|Dijon|Angers|" +
        "Villeurbanne|Nîmes|Clermont-Ferrand|Aix-en-Provence|Aix-les-Bains|Aix|Le Mans|Brest|Tours|Amiens|Annecy|Limoges|Metz|Boulogne-Billancourt|" +
        "Boulogne-sur-Mer|Perpignan|Besançon|Orléans|Rouen|Montreuil|Argenteuil|Mulhouse|Caen|Nancy|Saint-Denis|Roubaix|Tourcoing|Nanterre|Vitry-sur-Seine|" +
        "Créteil|Avignon|Poitiers|Aubervilliers|Asnières-sur-Seine|Colombes|Versailles|Dunkerque|Courbevoie|Aulnay-sous-Bois|Cherbourg|Rueil-Malmaison|Pau|" +
        "Béziers|La Rochelle|Champigny-sur-Marne|Cannes|Antibes|Calais|Saint-Nazaire|Mérignac|Drancy|Colmar|Ajaccio|Bastia|Bourges|Issy-les-Moulineaux|" +
        "Levallois-Perret|Quimper|La Seyne-sur-Mer|La Seyne|Noisy-le-Grand|Villeneuve-d'Ascq|Neuilly-sur-Seine|Valence|Antony|Cergy|Vénissieux|Pessac|Troyes|" +
        "Clichy|Ivry-sur-Seine|Chambéry|Lorient|Montauban|Niort|Sarcelles|Villejuif|Hyères|Saint-Quentin|Beauvais|Épinay-sur-Seine|Cayenne|Cholet|Meaux|Pantin|" +
        "Évry|Fréjus|Saint-Raphaël|Vannes|Narbonne|La Roche-sur-Yon|Grasse|Arles|Laval|Sartrouville|Maisons-Alfort|Clamart|Vincennes|Évreux|Martigues|Bayonne|" +
        "Biarritz|Anglet|Brive-la-Gaillarde|Brive|Carcassonne|Charleville-Mézières|Blois|Albi|Belfort|Chartres|Châlons-en-Champagne|Chalon-sur-Saône|" +
        "Saint-Brieuc|Saint-Malo|Tarbes|Alès|Castres|Arras|Douai|Lens|Valenciennes|Cambrai|Maubeuge|Compiègne|Creil|Melun|Fontainebleau|Mâcon|Bourg-en-Bresse|" +
        "Roanne|Nevers|Auxerre|Sens|Montluçon|Moulins|Vichy|Aurillac|Rodez|Millau|Cahors|Figeac|Agen|Périgueux|Bergerac|Angoulême|Cognac|Saintes|Royan|" +
        "Rochefort|Libourne|Arcachon|La Teste-de-Buch|Dax|Mont-de-Marsan|Lourdes|Auch|Foix|Pamiers|Sète|Agde|Lunel|Le Puy-en-Velay|Le Puy|Mende|Privas|Aubenas|" +
        "Montélimar|Orange|Carpentras|Cavaillon|Apt|Salon-de-Provence|Istres|Miramas|Vitrolles|Marignane|Aubagne|La Ciotat|Cassis|Gardanne|Manosque|" +
        "Digne-les-Bains|Digne|Sisteron|Gap|Briançon|Embrun|Barcelonnette|Draguignan|Brignoles|Saint-Tropez|Sainte-Maxime|Cogolin|Cavalaire-sur-Mer|Cavalaire|" +
        "Le Lavandou|Bormes-les-Mimosas|La Londe-les-Maures|La Londe|La Crau|La Garde|La Valette-du-Var|La Valette|Le Pradet|Carqueiranne|Cuers|Solliès-Pont|" +
        "Solliès-Toucas|Pierrefeu-du-Var|Puget-Ville|Le Luc|Le Muy|Les Arcs|Vidauban|Lorgues|Roquebrune-sur-Argens|Fayence|Six-Fours-les-Plages|Six-Fours|" +
        "Sanary-sur-Mer|Sanary|Bandol|Ollioules|Le Beausset|Saint-Cyr-sur-Mer|Le Castellet|Saint-Mandrier-sur-Mer|Saint-Mandrier|Saint-Maximin-la-Sainte-Baume|" +
        "Saint-Maximin|Cagnes-sur-Mer|Vence|Menton|Mandelieu-la-Napoule|Mandelieu|Mougins|Le Cannet|Vallauris|Valbonne|Sophia Antipolis|Villefranche-sur-Mer|" +
        "Villefranche-sur-Saône|Beaulieu-sur-Mer|Porto-Vecchio|Bonifacio|Calvi|Corte|Vienne|Voiron|Bourgoin-Jallieu|Albertville|Annemasse|Thonon-les-Bains|" +
        "Thonon|Évian-les-Bains|Évian|Chamonix|Megève|Cluses|Sallanches|Bourg-Saint-Maurice|Courchevel|Val-d'Isère|Tignes|Oyonnax|Gex|Lons-le-Saunier|Dole|" +
        "Pontarlier|Montbéliard|Vesoul|Beaune|Le Creusot|Montceau-les-Mines|Autun|Chaumont|Langres|Bar-le-Duc|Verdun|Épinal|Saint-Dié-des-Vosges|Saint-Dié|" +
        "Lunéville|Toul|Thionville|Forbach|Sarreguemines|Haguenau|Sélestat|Saverne|Épernay|Sedan|Rethel|Laon|Soissons|Château-Thierry|Abbeville|Le Touquet|" +
        "Berck|Saint-Omer|Béthune|Hazebrouck|Armentières|Dieppe|Fécamp|Étretat|Honfleur|Deauville|Trouville|Lisieux|Bayeux|Saint-Lô|Granville|Avranches|Alençon|" +
        "Argentan|Flers|Vernon|Mantes-la-Jolie|Poissy|Saint-Germain-en-Laye|Rambouillet|Pontoise|Massy|Palaiseau|Corbeil-Essonnes|Étampes|Provins|" +
        "Marne-la-Vallée|Torcy|Roissy|Orly|Dreux|Châteaudun|Vendôme|Romorantin|Châteauroux|Vierzon|Montargis|Gien|Pithiviers|Saumur|Chinon|Loches|Amboise|" +
        "Châtellerault|Thouars|Parthenay|Fontenay-le-Comte|Les Sables-d'Olonne|Les Herbiers|Challans|Pornic|La Baule|Guérande|Redon|Fougères|Vitré|Dinan|Dinard|" +
        "Lannion|Guingamp|Morlaix|Concarneau|Pontivy|Auray|Quiberon|Guéret|Tulle|Ussel|Issoire|Riom|Thiers|Saint-Flour|Tarare|Givors|Romans-sur-Isère|" +
        "Villefontaine|Oullins|Vaulx-en-Velin|Bron|Caluire|Écully|Fort-de-France|Pointe-à-Pitre|Basse-Terre|Saint-Pierre|Nouméa|Papeete|Mamoudzou|Monaco|Genève|" +
        "Lausanne|Zurich|Bâle|Berne|Neuchâtel|Fribourg|Montreux|Sion|Lugano|Bruxelles|Liège|Namur|Charleroi|Mons|Anvers|Gand|Bruges|Ostende|Luxembourg|" +
        "Amsterdam|Rotterdam|La Haye|Utrecht|Londres|Manchester|Liverpool|Édimbourg|Glasgow|Dublin|Belfast|Berlin|Munich|Francfort|Hambourg|Cologne|Düsseldorf|" +
        "Stuttgart|Leipzig|Dresde|Salzbourg|Prague|Budapest|Varsovie|Cracovie|Bucarest|Sofia|Belgrade|Zagreb|Ljubljana|Athènes|Thessalonique|Istanbul|Ankara|" +
        "Rome|Milan|Turin|Gênes|Venise|Vérone|Bologne|Pise|Sienne|Naples|Palerme|Catane|Bari|Vintimille|San Remo|Sanremo|Madrid|Barcelone|Valencia|Séville|" +
        "Grenade|Malaga|Bilbao|Saint-Sébastien|Gérone|Figueras|Alicante|Saragosse|Palma|Ibiza|Lisbonne|Porto|Faro|Copenhague|Stockholm|Oslo|Helsinki|Reykjavik|" +
        "Moscou|Kiev|Riga|Vilnius|Tallinn|Andorre-la-Vieille|Andorre|Alger|Oran|Constantine|Tunis|Sousse|Djerba|Rabat|Casablanca|Marrakech|Fès|Tanger|Agadir|" +
        "Le Caire|Dakar|Abidjan|Bamako|Kinshasa|Tel Aviv|Jérusalem|Beyrouth|Dubaï|Abou Dabi|Doha|Montréal|Québec|Ottawa|Toronto|Vancouver|New York|Boston|" +
        "Washington|Chicago|Miami|Los Angeles|San Francisco|Las Vegas|Mexico|Cancún|La Havane|Punta Cana|Bogota|Lima|Rio de Janeiro|Rio|São Paulo|Buenos Aires|" +
        "Tokyo|Kyoto|Osaka|Séoul|Pékin|Shanghai|Hong Kong|Singapour|Bangkok|Hanoï|Bali|Bombay|New Delhi|Sydney|Melbourne"
}
