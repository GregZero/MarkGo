# Journal des modifications

Toutes les évolutions notables de MarkGo sont notées ici. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) et les versions suivent le [versionnage sémantique](https://semver.org/lang/fr/). Le projet est en bêta (0.x) : le format des données peut encore évoluer, toujours avec une version de schéma et une migration.

## [Non publié]

## [0.8.1] - 2027-01-01

Partage plus simple et étendu aux enseignes et aux tickets, d'après les retours de Greg sur la 0.8.0 (Android et web).

### Ajouté
- « Partager avec » aussi dans la modification d'une enseigne et dans un ticket d'achat. Un ticket reste privé tant que vous ne le partagez pas ; partagé, il montre le montant, l'enseigne, les articles et la photo. Les tickets reçus ne comptent pas dans vos totaux.
- Bouton « Soldé » sur un ticket, une fois les comptes réglés : il n'est plus modifiable, par personne. Seul celui qui a payé peut le solder, et le rouvrir.
- « Acheté le 31 déc. par Léa » ouvre le ticket quand Léa l'a partagé.

### Modifié
- Menu ⋮ → « Partage et dossiers… » : une seule fenêtre pour votre pseudo, votre dossier personnel et vos dossiers partagés. « Changer de dossier » s'y trouve pour chacun et quitte le menu Données.
- Un seul bouton « Ajouter un dossier partagé », sans nom à inventer ni choix entre créer et rejoindre : un dossier vide est préparé, un dossier déjà partagé est rejoint. Il prend le nom du dossier, que l'on peut changer ensuite.
- Changer le dossier d'un partage garde ce que vous y partagez : tout suit dans le nouveau dossier.
- Pastilles des pseudos à droite de chaque ligne ou carte, juste avant l'étoile des favoris, et plus sur les icônes.
- Fiche d'une carte : « Partagée avec » indique le droit donné à chaque partage.

### Corrigé
- Web : les QR codes, Data Matrix et Aztec s'affichent de nouveau ; depuis la 0.6.15, seule leur valeur était écrite.
- Un partage dont le dossier est devenu inaccessible garde son nom, et on peut lui choisir un autre dossier.

## [0.8.0] - 2026-12-31

Partager des cartes et des listes avec d'autres personnes, sans compte ni serveur (Android et web).

### Ajouté
- Menu ⋮ → « Partages… » : un pseudo et une couleur pour vous, et des partages à créer ou à rejoindre. Un partage est un dossier à synchroniser avec d'autres personnes, par exemple avec Syncthing ; votre dossier MarkGo reste privé, seules les cartes et les listes choisies y sont copiées.
- « Partager avec » dans la modification d'une carte ou d'une liste : pour chaque partage, « Non », « Lecture seule » ou « Modification ».
- Cartes et listes reçues, rangées avec les vôtres. Une pastille à l'initiale montre avec qui vous partagez (en contour) ou de qui ça vient (pleine). Une fiche en lecture seule porte un cadenas ; on peut en garder une copie chez soi ou la masquer.
- Listes partagées : « ajouté par Léa », « coché par Tom », « Acheté le 31 déc. par Léa ». Les autres voient les articles achetés, mais ni le montant ni le ticket, qui restent dans votre dossier.
- Un article ou une enseigne venu d'un partage s'affiche avec sa fiche ; « Ajouter à mes articles » le met dans votre catalogue.
- Écran « Problèmes du dossier » : les copies de conflit des partages y apparaissent aussi.
- Données de démonstration : un partage « Maison (démo) » avec deux personnes, une carte et une liste reçues.
- Format des données : partages décrits au § 13 de `docs/DATA_FORMAT.md`. La version du schéma reste 2.

### Corrigé
- Android : les cartes, enseignes, articles et listes dont le nom commence par un accent (« Éponges ») sont classés à leur place, et non plus après le Z.

## [0.7.4] - 2026-12-29

Retours de Greg sur la 0.7.3 (Android et web).

### Modifié
- Catégories : l'ordre se choisit dans une liste « Trier par », à la place des boutons.
- Catégories, ordre alphabétique : « À compléter » est classé avec les A, donc en début de liste, au lieu de rester à la fin. Dans les ordres par date de modification et d'après les achats, il reste à la fin.

## [0.7.3] - 2026-12-28

Retours de Greg sur la 0.7.2 (Android et web).

### Ajouté
- Catégories : l'ordre se choisit, séparément pour les types d'enseigne et les rayons : manuel (avec les flèches, comme avant), alphabétique, par date de modification ou les plus utilisées, d'après les achats. Il vaut partout où les catégories s'affichent, listes de courses comprises, sur cet appareil ; l'ordre manuel est gardé.
- Modifier une liste : texte de l'icône (3 caractères) et couleurs (contour, lettre, fond), comme pour une carte ou un article, sans photo. L'icône de la liste les reprend partout.

### Modifié
- Passer en caisse : tant qu'aucune enseigne n'est choisie, la carte de fidélité apparaît grisée avec un « ? ». L'enseigne proposée est celle du dernier passage de la liste.

### Retiré
- Enseigne d'une liste : elle se choisit seulement en caisse. L'onglet Listes n'a donc plus d'affichage par groupes d'enseigne. Une liste dont le nom contient celui d'une enseigne (« Courses Lidl ») garde sa carte en haut et ses rayons en premier.

## [0.7.2] - 2026-12-28

Retours de Greg sur la 0.7.1 (Android et web).

### Ajouté
- Réglages généraux : un appui long sur un choix (style, thème, couleur des boutons, taille de l'interface, barre d'onglets et, sur la page web, disposition) montre l'onglet Cartes avec ce choix, sans rien enregistrer. Relâcher ramène aux réglages ; un appui bref choisit, comme avant.
- Listes : en mode Préparation, un petit crayon gris devant chaque article, à la place de la case du mode En course.

### Modifié
- Un article sans rayon est désormais dans le rayon « À compléter » : « Aucun rayon » et « Sans rayon » n'existent plus, et les articles déjà enregistrés sans rayon y apparaissent d'eux-mêmes. Dans une liste, les articles tapés à la main y sont aussi (avant : « Autres »). Supprimer un rayon y range ses articles.
- Précision : le logo MarkGo prend la couleur des boutons, dans un ton clair pour rester lisible sur le bandeau bleu.

### Retiré
- Précision : les quatre derniers chiffres du numéro à droite des cartes. Le numéro complet reste dans la fiche, et « Numéro raccourci » dans les réglages de l'onglet.

## [0.7.1] - 2026-12-28

Nouveau style Précision, d'après les visuels validés par Greg (Android et web).

### Ajouté
- Style « Précision », à choisir dans les Réglages généraux à côté de « Portefeuille » (toujours affiché par défaut) et « Classique » : bandeau bleu en haut, angles nets, lignes plus serrées séparées par un trait, titres de groupe en bandeau avec leur nombre, chiffres alignés, police IBM Plex embarquée (licence SIL OFL). En clair, en sombre et en noir pur.
- Précision : les cartes s'affichent en lignes, avec les quatre derniers chiffres de leur numéro à droite ; chaque onglet indique combien d'éléments il contient. Couleur des boutons : bleu par défaut, vert, noir, orange ou violet, réglée à part des autres styles.

### Modifié
- Portefeuille (Android) : le détail sous les noms est en gris, comme sur les visuels ; le nom d'une liste ouverte et « Open Food Facts » ne sont plus coupés sur un petit téléphone.

### Corrigé
- Page web : la police du style Portefeuille n'était pas publiée avec la page, qui affichait celle de l'appareil.
- Page web : en Portefeuille, le choix « Vert » pour la couleur des boutons donnait des boutons noirs.

## [0.7.0] - 2026-12-27

Nouveau style Portefeuille, d'après les visuels validés par Greg (Android et web).

### Ajouté
- Style « Portefeuille », affiché par défaut : cartes pleines aux couleurs des enseignes, favorites empilées en tête de l'onglet Cartes, lignes réunies dans des pavés arrondis, grands titres, petites fenêtres et menus redessinés, police Hanken Grotesk embarquée (licence SIL OFL). En clair, en sombre et en noir pur.
- Réglages généraux : choix du style, « Portefeuille » ou « Classique » (l'affichage d'avant, inchangé). Chaque style garde sa couleur de boutons et sa disposition de l'onglet Cartes ; Portefeuille ajoute la couleur « Noir ».
- Listes : barre de progression des articles pris, dans l'onglet Listes et en haut d'une liste ouverte (Portefeuille).

### Modifié
- Portefeuille : dans l'onglet Achats, l'enseigne est affichée en premier, la date en dessous et le montant à droite.
- Données de démo : une deuxième carte favorite, pour voir l'empilement.

### Retiré
- Icônes d'adresse et de lien dans la barre du haut des fiches (ajoutées en 0.6.25). L'adresse et le lien restent cliquables dans la fiche.

## [0.6.25] - 2026-12-27

Retours de Greg sur la 0.6.24 (Android et web).

### Ajouté
- Carte ou enseigne avec un lien : une icône de lien dans la barre du haut de la fiche l'ouvre. Pour une enseigne, une adresse postale montre une icône de repère qui l'ouvre sur la carte, et un site web saisi comme adresse s'ouvre dans le navigateur.

### Modifié
- Logo MarkGo en haut : même dessin et mêmes proportions que l'icône de l'appli, en contour. Dans l'icône de l'appli, le logo est réduit de 10 % pour garder ses coins sur les téléphones à icônes rondes.
- Icône Articles : un sac élargi avec son anse, aussi sur le bouton d'ajout d'un article.
- Écrans de modification : le titre est « Modifier » suivi du nom ; l'aperçu de l'icône disparaît (elle est dans la barre du haut) ; partie « Couleurs de l'icône » ; libellés, titres, flèches et contours à la couleur d'accent, boutons remplis, cadres de photo en pointillés.
- Article : « Rechercher avec » Open Food Facts et Google Lens (Android), deux boutons égaux qui tiennent dans la largeur ; « Scanner » devient une icône à droite du code-barres (Android).
- Page web : le bouton « + Liste » des articles n'est plus affiché que sur ordinateur ; sur smartphone, on fait glisser l'article vers la droite.
- Page web : la barre de progression ne s'affiche plus qu'au premier chargement ; ensuite, « mise à jour… » à côté du nom du dossier.
- Fiches en modification : la disquette est grise tant qu'il n'y a rien à enregistrer et verte dès qu'il y a une modification, en face de la flèche rouge.

### Corrigé
- Page web : choisir une couleur d'icône, ou les couleurs depuis une photo, ne passait pas la flèche au rouge.
- Page web sur smartphone : la flèche et la disquette passent au-dessus du clavier au lieu d'être cachées derrière.

## [0.6.24] - 2026-12-26

Retours de Greg sur la 0.6.23 (Android et web).

### Modifié
- Icône des listes redessinée : une feuille au coin plié avec des coches et des lignes, dans la barre d'onglets, le bouton « Nouvelle liste » et partout où il est question de listes. L'icône de chaque liste garde sa lettre, à côté des coches.
- Articles : glisser un article vers la droite demande à chaque fois dans quelle liste l'ajouter (la dernière utilisée en premier, ou une nouvelle). Le message permet toujours d'annuler.
- Fiches d'une carte, d'un magasin, d'un article, et liste ouverte : l'icône et le nom de l'élément prennent la place du logo MarkGo, dans une bande légèrement grisée comme sur les onglets, sans être répétés en dessous. La flèche de retour flotte en bas à gauche.
- Icônes d'enseigne aux coins arrondis.
- La disquette d'enregistrement flotte en bas à droite des fiches en modification, en face de la flèche (sur Android, elle reste au-dessus du clavier pendant la saisie).
- En course, « Passer en caisse » reste centré en bas de l'écran.
- Nouvel onglet « Achats » (portefeuille avec un €) : l'historique des passages en caisse, avant dans l'onglet Listes.
- Barre d'onglets : icônes seules par défaut ; les noms s'affichent avec l'option « Noms des onglets » des Réglages généraux. Sans les noms, une autre option agrandit les icônes.
- « Magasin » devient « Enseigne » dans tous les textes affichés, pour convenir aussi à un restaurant ou un autre commerce. Les fichiers du dossier ne changent pas.
- Création et modification d'une carte, d'une enseigne, d'un article ou d'une liste, et fiche d'un passage en caisse : même bande en haut, avec l'icône qui suit en direct le nom, la photo et les couleurs choisis ; la flèche de retour, rouge s'il y a des modifications non enregistrées, flotte en bas à gauche (cachée sur Android pendant la saisie au clavier).
- Ajout rapide (en course) : « Fiche complète » et « Scanner un article » deviennent des icônes, et une icône appareil photo prend une photo simple, sans recadrage, enregistrée avec l'article ; elle se retouche ou se refait plus tard dans sa fiche.
- Liste en Préparation : les noms des articles ont la même taille que dans les onglets (ils étaient plus petits sur Android, moins gras sur le web). En course, rien ne change.

### Retiré
- Articles : le bouton flottant qui choisissait la liste des articles glissés.

## [0.6.23] - 2026-12-24

Retours de Greg sur la 0.6.22 (Android et web).

### Ajouté
- Appui long sur une carte, un magasin, un article ou une liste, dans son onglet : ouvre directement la modification. Une couleur remplit la ligne pendant l'appui ; relâcher avant la fin ouvre la fiche, comme un appui bref. Sur le web, à la souris aussi ; le double clic et le clic droit font de même. Après la modification, on revient à l'onglet.
- Articles : glisser un article vers la droite l'ajoute à la liste choisie, ou en ajoute un de plus s'il y est déjà ; un message permet d'annuler. Un bouton flottant montre cette liste et permet d'en changer ou d'en créer une ; sans liste choisie, le premier glissement la demande. Choix gardé sur chaque appareil.
- Fiche article : « + Nouveau magasin… » dans le choix du magasin habituel.

### Modifié
- Liste en course : seule la case coche un article, un appui sur son titre ne fait plus rien. L'appui long ouvre toujours sa petite fenêtre, avec le même remplissage coloré.
- Petite fenêtre d'un article de liste : le champ « Précision (marque, taille…) » devient « Précisions pour la quantité dans cette liste ».
- Onglet Articles : l'appui long n'ouvre plus « Ajouter à une liste », qui reste dans la fiche de l'article.

## [0.6.22] - 2026-12-21

Retours de Greg sur la 0.6.21 (Android et web).

### Modifié
- Listes : en Préparation, un appui sur un article ouvre une petite fenêtre avec « − quantité + » comme dans Parcourir, la précision, « Fiche de l'article » et « Retirer de la liste » ; enregistrée à la fermeture. En course, un appui long (clic droit sur le web) ouvre la même fenêtre, l'appui simple coche toujours.
- Quantités : le nombre devient une pastille « 2 kg ▾ » (« 2 u ▾ » sans unité) qui règle la quantité et l'unité (u, kg, g, L, cl, lot ou autre), dans la fenêtre d'article et dans Parcourir. Sans unité, rien n'est écrit dans le fichier.
- Boutons « nouveau… » : le picto de ce qu'on ajoute avec un petit + (carte, magasin, sac des articles, liste), en boutons flottants discrets sur tous les écrans, y compris le + d'une liste et l'icône « Nouvel article » de Parcourir. Sur le web, « + Nouvelle carte », « + Nouveau magasin »… deviennent eux aussi des boutons flottants.
- Mode de la liste : un caddie à côté de la loupe, vide en Préparation, coché en course.
- Petites fenêtres : contour couleur d'accent.
- Passer en caisse : titre centré, seulement le nombre d'articles, croix rouge à gauche et coche à droite ; la photo du ticket ouvre directement l'appareil photo (sur téléphone). Ailleurs, le choix entre prendre une photo et choisir une image reste.

## [0.6.21] - 2026-12-20

Retours de Greg sur la 0.6.20 (Android et web).

### Modifié
- Listes : le mode se choisit avec une case discrète à côté de la loupe (vide = Préparation, cochée = En course), à la place des deux puces.
- Préparation : la liste à remplir, sans cases à cocher, sans passage en caisse ni ajout rapide. Dans l'écran du + (Parcourir), une petite icône sur la ligne « Filtrer » crée directement un article (fiche complète).
- En course : « Passer en caisse (n) » flottant en bas, toujours visible, grisé tant que rien n'est coché ; l'ajout rapide n'a plus que son pictogramme. Android : le scan est dans la fenêtre d'ajout rapide, à côté de « Fiche complète… ».
- Fiche courte d'un nouvel article depuis une liste : accès à « Fiche complète… » (Android).
- Passer en caisse : une fois le magasin choisi, l'icône de sa carte de fidélité affiche le code ; on revient ensuite à la fenêtre, saisie gardée. La fenêtre ne se ferme plus en touchant à côté ; boutons ronds, croix rouge pour annuler et coche couleur d'accent pour valider.
- Noms de catégories (titres des groupes) en couleur d'accent dans tous les onglets et les listes ; total du ticket et disquette d'un passage de l'historique en couleur d'accent.
- Fiche magasin : « Listes en cours » montre aussi les listes qui ont des articles à acheter dont c'est le magasin habituel, avec leur nombre.

### Ajouté
- Fiche article : Nutri-Score, groupe NOVA et additifs d'Open Food Facts, lus en ligne d'après le code-barres (rien n'est enregistré dans le dossier).
- Nouvel article : lien discret « Chercher plutôt dans Yuka » quand le code est inconnu d'Open Food Facts et de ses bases sœurs (Yuka n'a pas d'API publique : le code se scanne dans Yuka).

## [0.6.20] - 2026-12-20

Retours de Greg sur la 0.6.19 (Android et web).

### Ajouté
- Listes : chaque liste a deux modes, « Préparation » et « En course », choisis en haut de la liste (mémorisés sur cet appareil). En course : écran simplifié, articles par rayon, grosses cases, un appui sur la ligne coche l'article qui descend dans le panier jusqu'au passage en caisse ; pas de suggestions ni de modification des articles.
- Listes : bouton « Ajout rapide » (un plus et un bonhomme qui court), dans les deux modes. On tape le nom, le rayon est prérempli à « À compléter » et modifiable ; l'article est créé dans le catalogue (ou repris s'il existe déjà sous ce nom) et ajouté à la liste. « Fiche complète… » ouvre Nouvel article avec ce qui est déjà saisi.
- Page web : indicateur de lecture du dossier (barre animée sous l'en-tête et, au premier chargement, le nombre de fichiers lus).

### Modifié
- Réglages de l'onglet : plus de « Disposition », le bouton d'affichage de l'onglet suffit.
- Liens vers l'extérieur (adresse d'un magasin, site web d'une carte) en bleu souligné ; la couleur d'accent reste pour la navigation dans l'appli.
- Android : la barre du haut de l'écran principal est légèrement grisée, comme la barre d'onglets du bas.

### Corrigé
- Fiche article › Derniers achats : l'icône du magasin du passage en caisse s'affiche.

## [0.6.19] - 2026-12-20

Retours de Greg sur la 0.6.18 (Android et web).

### Ajouté
- Menu ⋮ › « Réglages de l'onglet » : la disposition (Lignes, Grille, Groupes ou Tris), les infos sous le nom et l'affichage compact se règlent séparément pour chaque onglet. Magasins, articles et listes peuvent n'afficher que le nom, comme les cartes.
- Page web : au lancement, la copie locale du dernier chargement s'affiche tout de suite (« mise à jour… » à côté du nom du dossier), pendant que le dossier est relu en arrière-plan. Utile surtout sur Chrome Android, où la lecture complète prend une vingtaine de secondes.

### Modifié
- « Réglages… » devient « Réglages généraux » : thème, taille de l'interface, taille des photos, et sur la page web une section « Page web » (disposition ordinateur ou smartphone). L'affichage des cartes, les catégories et le dossier n'y sont plus.
- « Changer de dossier » passe dans ⋮ › Données ; « Réduire les photos existantes » passe dans ⋮ › Outils.
- Page web : en version ordinateur aussi, les onglets ont le style de la version smartphone (icône au-dessus du nom, sans compteur), dans une barre fixée sous l'en-tête.
- Page web, version smartphone : boutons « + Nouvelle carte », « + Nouveau magasin », « + Nouvel article »… plus petits.

## [0.6.18] - 2026-12-20

Retours de Greg sur la page web ouverte dans Chrome sur téléphone (page web seulement, l'APK ne change pas).

### Ajouté
- Réglages › Disposition : « Version ordinateur » ou « Version smartphone », ou automatique selon la largeur de l'écran (choix mémorisé dans ce navigateur).
- Version smartphone : en-tête réduit, onglets Cartes, Magasins, Articles, Listes dans une barre en bas de l'écran comme l'appli, boutons plus petits.

### Modifié
- Les onglets portent les mêmes icônes que la barre du bas de l'appli.
- L'en-tête (logo, dossier, menu ⋮) reste en haut pendant le défilement, sur une seule ligne ; en version ordinateur, les onglets restent juste dessous.
- Chargement du dossier plus rapide, surtout sur Chrome Android : fichiers lus en parallèle, accès aux fichiers mémorisés, et plus de double lecture au retour de la fenêtre d'autorisation.

## [0.6.17] - 2026-12-20

Retours de Greg sur la 0.6.16 (Android et web).

### Modifié
- Liste : la section « Déjà payé » s'appelle « Déjà acheté », avec le lien « Acheté le … à …h… · magasin ». Seuls les articles déjà achetés sont barrés ; ceux du panier restent lisibles. Décocher un article déjà acheté demande une confirmation avant de le remettre à acheter.
- Historique des courses : l'heure du passage s'affiche avec la date.
- Fiche modifiée et pas encore enregistrée (carte, magasin, article, passage en caisse) : la flèche retour ronde passe en rouge.
- Photo affichée en grand : les boutons (Retoucher, Reprendre, Remplacer, Retirer) passent sur deux lignes au lieu de défiler.
- Catégories : le rayon « À compléter » ne peut plus être renommé, fusionné ni supprimé.
- Réglages › Affichage compact : s'applique à tous les onglets (magasins, articles, listes, historique), plus seulement aux cartes.

### Corrigé
- Page web : les adresses des scripts et de la feuille de style portent le numéro de version, pour qu'un navigateur ne mélange plus la nouvelle page avec les anciens scripts en cache (page vide jusqu'au Ctrl+F5).

## [0.6.16] - 2026-12-19

Retours de Greg sur la 0.6.15 (Android et web).

### Modifié
- **Après « Passer en caisse »**, les articles restent dans la liste, cochés, dans une section « Déjà payé » avec un lien « Payé le … · magasin » vers le passage en caisse. Ils ne repartent pas au passage suivant et ne comptent pas dans les quantités de « Ajouter des articles ». Les décocher les remet à acheter ; supprimer le passage les remet dans le panier (DATA_FORMAT § 4.5).
- Écran d'une liste : petit bouton vert « Passer en caisse (n) » et menu ⋮ dans la barre du haut, fixes, dans l'ordre bouton vert, carte du magasin, loupe, ⋮.
- Photo affichée en grand : bouton retour rond comme partout, et un toucher sur la photo la ferme.
- Recadrage d'une photo (carte, article, ticket) : choix de la résolution pour cette photo, le réglage « Taille des photos » étant proposé par défaut.
- Passage en caisse : « + Nouveau magasin… » dans le choix du magasin, à la caisse comme dans l'historique. Un « Autre article » tapé à la main est relié au catalogue, ou créé dans le rayon « À compléter ».
- Quitter une fiche modifiée sans l'enregistrer (flèche retour, geste retour d'Android, Échap sur le web) demande « Enregistrer / Quitter sans enregistrer / Annuler ».
- Historique des courses : l'icône d'affichage fonctionne (Lignes et Grille par mois, Groupes par magasin, avec les totaux). Sous-onglets Listes / Historique centrés.
- Onglet Magasins, affichage Groupes : par type de magasin au lieu de la première lettre.
- Catégories : une étiquette à gauche de la loupe dans l'onglet Articles remplace l'entrée du menu ⋮.
- Démo : un article déjà payé dans « Courses de la semaine ».

### Corrigé
- Affichage compact des cartes : l'étoile des favorites est de nouveau calée à droite.

## [0.6.15] - 2026-12-19

### Ajouté
- **Passer en caisse** (Android et web) : dans une liste, le bouton « Passer en caisse » sous le panier demande le magasin (celui de la liste est proposé), le total payé saisi à la main, une case « Le ticket contient aussi des articles hors liste » et une photo du ticket (noir et blanc, environ 30 Ko). Seuls les articles cochés partent dans l'historique ; les autres restent dans la liste, on peut repasser en caisse plus tard. Les listes ne sont plus liées à un seul magasin.
- **Historique des courses** : onglet Listes › sous-onglet « Historique », par mois avec le total du mois. Chaque passage en caisse reste modifiable : magasin, total, notes, photo du ticket, articles (quantités, retrait, ajout depuis le catalogue ou en texte libre une fois rentré), suppression.
- **Derniers achats** sur les fiches magasin et article.
- Format : dossier `checkouts/` (DATA_FORMAT § 4.7), photo `checkouts/<id>.ticket.jpg`. Les suggestions « À racheter » tiennent compte des passages en caisse. Démo : neuf passages en caisse sur deux mois, dont un avec ticket, et deux articles cochés prêts à passer en caisse.

### Modifié
- **Ajouter des articles à une liste** : chaque article montre toujours « − quantité + », avec la quantité réellement présente dans la liste (0 si absent) ; plus ajoute, moins retire, et à zéro l'article sort de la liste. Aussi dans l'affichage par rayons.
- Cocher un article le met seulement dans le panier : l'achat est noté au passage en caisse. L'historique des achats quitte le menu ⋮ pour l'onglet Listes.

## [0.6.14] - 2026-12-19

### Modifié
- **Logo de l'en-tête** (aperçu validé par Greg) : retour au dessin du matin, une carte en contour couleur d'accent sur fond transparent, le vrai code-barres Code 128 « MarkGo » dans la bande haute et « MarkGo » en gras dessous. Un tiers plus large que les icônes de cartes, sans agrandir la barre du haut. L'icône de l'appli ne change pas.

## [0.6.13] - 2026-12-19

### Ajouté
- **Couleurs d'icône des articles**, comme pour les cartes et les magasins : Contour, Lettre et Fond, ou « Couleurs depuis une photo ». Format : champs `color`, `textColor`, `bgColor` des articles (DATA_FORMAT § 4.3). Démo : « Pain de mie » en orange.
- **« Ajouter à une liste » → « + Nouvelle liste… »** : un petit champ pour le nom suffit, la liste est créée et l'article y est ajouté, sans ouvrir l'écran de création de liste.

### Modifié
- **Logo de l'en-tête** : rectangle en forme de carte, de la taille des icônes de cartes de la liste, texte lisible, version à côté ; la barre du haut ne grandit pas.
- **Icônes homogènes** : celles des articles et des listes ont la même largeur que celles des cartes et des magasins.
- **Actualiser** quitte les barres du haut pour le menu ⋮ › Outils. Les **données de démo** (ajouter/retirer) passent aussi de Données à Outils.
- **Menu ⋮** encadré sur un fond distinct, comme les listes déroulantes.
- **Cartes** : sous la dernière favorite, plus de trait fin collé au séparateur ; il ne reste que la séparation favorites/autres.

## [0.6.12] - 2026-12-19

### Ajouté
- **Importer un zip MarkGo** (menu ⋮ → Données) : l'inverse de l'export. Au choix : **Fusionner** (ajoute ce qui manque ; quand une fiche existe des deux côtés, la plus récemment modifiée est gardée ; rien n'est supprimé) ou **Remplacer** (le dossier prend le contenu du zip ; ce qui n'y est pas part à la corbeille, récupérable ; demande une confirmation). L'historique des achats est toujours réuni, sans doublon.

### Modifié
- **Logo de l'en-tête** : le dessin de l'icône de l'appli, en petit carré, aux couleurs du thème (le logo large de 0.6.11 prenait trop de place).
- **Champs de saisie et listes déroulantes** plus arrondis. Les listes déroulantes (choix du magasin, du rayon…) sont encadrées sur un fond légèrement différent ; « + Nouveau magasin… », « + Nouveau rayon… », « + Nouveau type… » sont en gras et en couleur d'accent.
- **Enregistrer** : une icône de disquette à la place du mot.
- **Menu ⋮ réorganisé** : Réglages, Catégories, Corbeille, Historique des achats, puis deux sous-menus : **Données** (exporter et importer un zip MarkGo, importer depuis Loyalty Card, données de démo) et **Outils** (problèmes du dossier, performances sur Android, changer de dossier).
- **Réglages en plein écran** avec le bouton retour, en deux parties : **Affichage** (thème, couleur, cartes, taille de l'interface) et **Application** (dossier synchronisé : actualiser, changer de dossier ; taille des photos).

## [0.6.11] - 2026-12-19

### Ajouté
- **Catégories cohérentes** (menu ⋮ → Catégories…, aussi dans Réglages) : deux familles, les **types de magasin** (Alimentation, Bricolage…) et les **rayons** (Crèmerie, Épicerie…). Le type se choisit sur le magasin ; une carte prend le type de son magasin, une carte sans magasin a le sien. Chaque rayon peut être relié aux types de magasin où on le trouve. Dans l'écran Catégories : renommer, fusionner, monter/descendre, relier un rayon à des types, supprimer. Partout, le même menu déroulant avec « + Nouveau… ».
- **Tris des cartes** (bouton d'affichage de l'onglet Cartes, à la place de « Groupes ») : **plus utilisées** (nombre d'ouvertures), **récentes** (« il y a 2 jours ») ou **par type de magasin**. Chaque ouverture d'une carte est notée dans l'historique de l'appareil, donc comptée sur tous les appareils.
- **Fiche d'un magasin** : un appui sur un magasin affiche d'abord sa fiche (type, adresse, notes, cartes et listes rattachées) ; le **crayon** sert à le modifier.
- **Fiche d'un article** : un appui sur un article affiche sa fiche (rayon, code-barres, magasin, nombre d'achats et dernier achat, « Ajouter à une liste ») ; le **crayon** sert à le modifier ; un appui sur la photo l'affiche en grand.
- **Couleurs depuis une photo** : reprend les couleurs principales du recto de la carte (ou de l'icône du magasin, ou d'une photo choisie) pour remplir Contour, Lettre et Fond, toujours modifiables ensuite.
- **Loupe** en haut de chaque onglet et de chaque liste : elle ouvre la recherche par nom et le filtre par type de magasin (cartes, magasins) ou par rayon (articles).
- **Réglages → Cartes** : « Infos sous le nom » (rien, magasin, numéro raccourci, ou les deux) et **affichage compact**.
- **Nouveau logo** : le mot MarkGo dans une carte de fidélité, avec un vrai code-barres (Code 128 lisible « MarkGo ») ; aux couleurs du thème dans l'en-tête, avec le numéro de version à côté. Il devient aussi l'icône de l'appli et de la page web.

### Modifié
- **Cartes** : par défaut, seul le nom est écrit (les infos sous le nom se règlent dans Réglages).
- **Bouton retour** rond, plein, couleur d'accent, sur tous les écrans.
- **Couleurs des icônes** plus claires et plus compactes : aperçu puis trois lignes nommées **Contour**, **Lettre**, **Fond** ; un appui ouvre la palette, avec « Aucune », « Comme le contour » ou « Transparent ».
- **Liste de courses** : en haut, seulement le retour, l'**icône de la carte du magasin** (un appui l'affiche pour la caisse ; magasin rattaché ou reconnu dans le nom de la liste) et la loupe. Ajouter un article : bouton **+ flottant** en bas à droite, et juste au-dessus un bouton **scanner** (Android). Les options de la liste (modifier, refaire, archiver) passent dans le menu ⋮ à côté du titre. Les rayons suivent l'ordre choisi, ceux du type du magasin en premier, puis « Autres rayons ».
- La recherche de l'onglet Articles n'est plus affichée en permanence : elle est derrière la loupe.

### Format des données
- Nouveau dossier `categories/` (§ 4.6), champ `type` sur les magasins et les cartes, événement `open` dans l'historique (§ 8.3). Version de schéma inchangée : les anciennes versions ignorent ces ajouts.

## [0.6.10] - 2026-12-18

### Ajouté
- **Thèmes** (menu ⋮ → Réglages… → Thème) : automatique (comme le téléphone ou l'ordinateur), clair ou sombre ; **noir pur** en sombre pour les écrans OLED ; **couleur d'accent** au choix, vert, bleu, orange ou violet. Sur Android 12 et plus, les **couleurs du fond d'écran** restent possibles (activées par défaut, comme avant). La page web a les mêmes réglages, sauf les couleurs du fond d'écran.
- **Blanc et gris** dans les couleurs des cartes et des magasins. Démo : Brico Plus en gris, carte Pharmacie au contour blanc sur fond vert.

### Modifié
- **Champs de recherche plus petits** sur tous les écrans qui en ont (Android et web).
- **Articles** : le choix du rayon se fait dans une **liste déroulante** au lieu de rangées de boutons, dans l'onglet Articles et dans l'ajout d'articles à une liste.
- **Fiche d'un article** : la photo est à gauche, entière (plus rognée), alignée avec le nom et la marque ; le **rayon se choisit dans une liste déroulante**, avec « + Nouveau rayon… » pour en créer un. Même liste dans la fiche courte créée depuis une liste.
- **Cartes** : une légère séparation entre les favorites et les autres ; les détails sous le nom sont écrits plus petit (sur tous les écrans en lignes).
- **Liste de courses** : le bouton **+ Ajouter un article** est en haut, à côté du scan (Android) ; il ouvre le choix des articles (recherche, rayon) et propose de **créer l'article** s'il n'existe pas, ou de le créer avec un code-barres tapé. La zone de saisie sous le titre disparaît.

## [0.6.9] - 2026-12-17

### Modifié
- **Bouton d'affichage sur chaque écran** (Android et web) : une icône en haut de chaque onglet (cartes, magasins, articles, listes) et de « Parcourir » montre l'affichage en cours ; chaque appui passe au suivant, Lignes → Grille → Groupes. Le choix est retenu par écran. Il n'est plus dans les Réglages, qui gardent la taille de l'interface et la taille des photos.

### Corrigé
- **L'appli se fermait en touchant « Scanner »** (Android) depuis la version optimisée (0.6.5) : l'optimiseur retirait ou renommait des parties du lecteur de codes-barres (ML Kit) et de l'appareil photo appelées indirectement. Elles sont maintenant conservées.

## [0.6.8] - 2026-12-13

### Modifié
- **Affichage réglable écran par écran** (menu ⋮ → Réglages…, Android et web) : Lignes, Grille ou Groupes se choisissent séparément pour les cartes, les magasins, les articles, les listes et « Parcourir ». Chaque écran part du choix fait en 0.6.7. La taille de l'interface reste commune à toute l'appli.

## [0.6.7] - 2026-12-12

### Ajouté
- **Réglages** (menu ⋮ → Réglages…, Android et web) : un seul écran pour les réglages de l'appareil, qui remplace « Taille des photos… ».
- **Taille de l'interface** : Petite (85 %), Normale, Grande (115 %) ou Très grande (130 %). Texte, boutons, icônes et marges changent ensemble, en plus de la taille de police d'Android ou du zoom du navigateur.
- **Affichage des listes** pour les quatre onglets (cartes, magasins, articles, listes), au choix dans les Réglages :
  - **Lignes** : icône, nom et détails, comme avant ;
  - **Grille** : vignettes avec la photo (recto d'une carte, photo d'un article, icône sinon) ;
  - **Groupes** : bandeaux repliables, cartes par magasin (favorites en tête), articles par rayon, listes par magasin, magasins par lettre ; une recherche ouvre tous les groupes.
  C'est le même réglage que les mises en page de « Parcourir » : changer l'un change l'autre.

### Modifié
- Harmonisation : mêmes titres de groupe partout (rayons, panier, historique, corbeille, problèmes du dossier) et une échelle de tailles de texte commune sur la page web, alignée sur Android.
- **Cadre de scan carré** (Android) au lieu d'un rectangle, mieux adapté aux QR codes ; les codes-barres classiques y entrent aussi.

## [0.6.6] - 2026-12-12

### Modifié
- **Parcourir les articles depuis une liste** (Android et web) : plein écran sur Android et grande fenêtre sur le web, au lieu d'une petite boîte. Trois mises en page au choix en haut de l'écran, mémorisées sur l'appareil :
  - **Lignes** (par défaut) : grandes vignettes, bouton + pour ajouter, puis quantité réglable sur place avec − et + (− à 1 retire l'article de la liste) ; toucher la vignette affiche la photo en grand ;
  - **Grille** : vignettes photo, toucher pour ajouter ou retirer, appui long (clic droit sur le web) pour voir la photo en grand ;
  - **Rayons** : un bandeau par rayon, à ouvrir ou fermer ; une recherche ouvre les rayons qui ont un résultat.
- Le bas de l'écran compte les articles ajoutés.

## [0.6.5] - 2026-12-12

### Modifié
- **Appli Android bien plus fluide** : l'APK publié est désormais la version optimisée de l'appli, et non plus la version de développement (« debug »), très lente avec l'interface Compose (navigation entre écrans, menu ⋮, défilement). Il est signé avec la même clé et remplace la version installée sans rien perdre. Il est aussi plus léger à télécharger.

### Ajouté
- **Taille des photos** (menu ⋮, Android et web) : choisir pour cet appareil des photos normales (cartes 1280 px, articles 800 px), réduites (1024 / 600 px) ou petites (800 / 400 px). Le bouton « Réduire les photos existantes » réduit aussi les photos déjà enregistrées. Seules celles qui y gagnent au moins 10 % sont réécrites, et le gain total s'affiche à la fin.

## [0.6.4] - 2026-12-12

### Ajouté
- **Photo en grand** (Android et web) : toucher la photo d'un article dans sa fiche l'affiche en grand, avec en bas les options Retoucher, Reprendre (Android), Remplacer et Retirer. Même chose pour les photos recto et verso dans la modification d'une carte. Sur Android, pincer pour zoomer et toucher deux fois pour revenir.
- Dans une liste, toucher la miniature d'un article affiche sa photo en grand. Les photos de la fiche d'une carte s'ouvrent aussi en grand.
- Démo : l'article « Pommes » a une photo.

### Modifié
- **Fiche carte** : seul le champ « Site web » reste pour le compte en ligne, et l'adresse s'ouvre d'un toucher. L'identifiant et les notes de compte ne sont plus proposés ; s'ils existent déjà, ils restent dans le fichier sans être affichés.

## [0.6.3] - 2026-12-12

### Modifié
- **Retour immédiat après « Enregistrer »** (Android) : l'écran affiche tout de suite l'article, la carte, le magasin ou la ligne de liste enregistrés, et l'écriture dans le dossier se fait ensuite en arrière-plan. Même chose pour cocher, ajouter ou retirer un article d'une liste et pour les favoris. Une erreur d'écriture reste signalée, et l'écran montre alors ce qui a vraiment été écrit.

### Ajouté
- **Écran « Performances »** (menu ⋮, Android) : temps mesurés sur le téléphone pour lister les dossiers, lire et écrire les fichiers, décoder les photos et relire tout le dossier, avec la taille du dossier. Remettre à zéro, refaire l'action lente, puis lire les chiffres. Rien ne quitte le téléphone. La page web, qui lit le dossier directement, n'en a pas besoin.

## [0.6.2] - 2026-12-12

### Corrigé
- **Appli Android lente après chaque enregistrement** (retour long après « Enregistrer » un article, une carte, une liste…) : l'appli relisait un à un tous les fichiers du dossier et redécodait toutes les photos à chaque modification. Elle ne rouvre plus que les fichiers qui ont changé (d'après leur date et leur taille), garde les photos déjà affichées, décode les icônes en petite taille et revient à l'écran précédent dès la relecture terminée. Les modifications venues d'un autre appareil par Syncthing restent prises en compte.
- Page web : les photos déjà affichées ne sont plus rechargées après chaque enregistrement.

## [0.6.1] - 2026-12-09

### Corrigé
- **QR code redessiné plus dense que l'original** (Android) : une valeur faite de lettres puis de longues suites de chiffres (carte Grand Frais, par exemple) donnait un QR plus grand et plus serré que celui de la carte, donc moins facile à lire en caisse. Le dessin mélange maintenant les modes lettres et chiffres et retrouve la taille de l'original. Le contenu scanné était déjà exact. La page web dessinait déjà le code à la bonne taille.

## [0.6.0] - 2026-12-06

### Ajouté
- **Écran « Problèmes du dossier »** (menu ⋮, ou toucher le bandeau d'alerte), sur Android et sur le web :
  - **conflits Syncthing** : les deux versions côte à côte, avec leur date et les champs qui diffèrent (magasin et article affichés par leur nom) ; « Garder celle-ci » réenregistre la version choisie comme la plus récente sur tous les appareils, puis efface la copie de conflit ;
  - **fichiers illisibles** (vides, tronqués, abîmés) avec un message clair et le détail technique ; bouton « Effacer » sur confirmation ;
  - **listes incomplètes** (dossier de liste encore sans `_list.json`).
- **Exporter en zip** (menu ⋮) : tout le dossier, fiches, photos et historique, dans un seul fichier `MarkGo-AAAA-MM-JJ.zip`, à garder en sauvegarde ou à décompresser comme dossier MarkGo.
- Données de démo : une copie de conflit fictive de la carte « Médiathèque », pour essayer l'écran des problèmes.

### Modifié
- **Messages d'erreur clairs** à l'enregistrement : dossier introuvable ou déplacé, plus de place, accès retiré par le navigateur, fichier verrouillé pendant la synchronisation. Après une erreur, le dossier est relu pour que l'écran montre ce qui est vraiment enregistré.
- Vider la corbeille efface aussi les copies de conflit des objets effacés.

### Corrigé
- Un conflit Syncthing sur le fichier d'une liste (`_list.json`) était pris pour un article illisible ; il est maintenant traité comme les autres conflits.
- La copie de conflit d'un journal d'achats était ignorée : ses achats sont maintenant réunis avec ceux du journal, sans doublon.

## [0.5.4] - 2026-12-06

### Ajouté
- **Pivoter une photo** : bouton « ↻ Pivoter » (quart de tour) dans l'écran de recadrage, sur Android et sur le web.
- **Retoucher une photo déjà enregistrée** : depuis la fiche en modification (carte, magasin, icône, article), « Retoucher » rouvre la photo actuelle pour la recadrer et la pivoter. Le réenregistrement la réduit aussi à la taille prévue, ce qui allège les anciennes photos.

### Modifié
- **Photos d'articles plus légères** : côté le plus long ramené de 1280 à 800 px (prise, choix de fichier et photo Open Food Facts), sur Android et sur le web. Les photos de cartes restent à 1280 px pour garder les petits caractères lisibles, les icônes à 256 px.

## [0.5.3] - 2026-12-04

### Ajouté
- **Parcourir le catalogue par rayon** : dans une liste, le bouton « Parcourir » ouvre les articles groupés par rayon, avec un filtre par rayon et par texte ; chaque article s'ajoute d'un toucher, et la fenêtre reste ouverte pour en ajouter plusieurs. Ceux déjà dans la liste sont marqués.
- **Onglet Articles** : les articles sont groupés par rayon, et des puces (« Tous », chaque rayon avec son nombre d'articles, « Sans rayon ») filtrent la liste, en plus de la recherche.
- **Autres bases libres** : un code inconnu d'Open Food Facts est cherché ensuite dans Open Beauty Facts, Open Pet Food Facts et Open Products Facts (gratuites, sans compte). La fiche indique quelle base a trouvé le produit.

## [0.5.2] - 2026-12-04

### Corrigé
- Open Food Facts : un code absent de la base affichait « erreur HTTP 404 » sur Android. Il est maintenant signalé comme produit inconnu, à compléter à la main. Sur le web, une vraie panne du serveur n'est plus confondue avec un produit inconnu.

## [0.5.1] - 2026-12-04

### Ajouté
- **Marque** d'un article (facultative), affichée sous le nom et prise en compte dans la recherche.
- **Recadrage des photos** juste après la prise ou le choix : carré pour une icône, format carte bancaire pour le recto et le verso d'une carte, libre pour un article. Même chose sur le web à l'import d'un fichier.
- **Créer un article depuis une liste** : quand aucun article ne correspond au texte tapé, la ligne « Créer l'article "…" » ouvre un petit formulaire puis ajoute l'article à la liste.
- **Ajouter à une liste** : appui long sur un article (clic droit ou bouton « + Liste » sur le web) et bouton dans la fiche ; la dernière liste utilisée est proposée en premier.
- **Open Food Facts** : au scan d'un code inconnu, nom, marque et photo sont pré-remplis depuis la base libre Open Food Facts (sans compte, connexion internet nécessaire). Bouton « Chercher sur Open Food Facts » dans la fiche, aussi sur le web.
- **Rechercher avec Google Lens** (Android) : envoie la photo de l'article à Google Lens.
- Données de démo : marques, une liste archivée, un historique d'achats pour voir les suggestions.

### Modifié
- L'icône d'un article est un simple rectangle à contour, de même hauteur que les autres icônes.

## [0.5.0] - 2026-12-04

### Ajouté
- **Articles**, nouvel onglet sur Android et sur le web : catalogue des produits achetés (nom, photo, code-barres, rayon, unité par défaut, magasin habituel, notes), avec recherche.
- **Listes de courses modifiables** : créer, renommer, choisir le magasin, archiver, supprimer ; ajouter un article du catalogue (proposé pendant la frappe) ou un texte libre, avec quantité ; articles groupés par rayon, cochés en bas dans « Dans le panier ».
- **Refaire cette liste** : nouvelle liste avec les mêmes articles, tous décochés.
- **Scan en magasin** (Android) : scanner un produit coche son article dans la liste ; un produit du catalogue absent de la liste y est ajouté coché ; un code inconnu ouvre la création de l'article. Sur le web, taper le code-barres dans le champ d'ajout fonctionne aussi.
- **Historique des achats** (menu ⋮) : chaque article coché est noté dans le journal de l'appareil ; décocher annule l'achat.
- **Suggestions « À racheter »** dans une liste, tirées de la fréquence des achats.
- Corbeille étendue aux articles et aux listes ; données de démo complétées (6 articles, une liste).
- Format : champ `storeId` (magasin habituel) sur un produit.

## [0.4.5] - 2026-12-04

### Modifié
- **Format du dossier, schéma 2** : chaque photo est rangée à côté de sa fiche (`cards/<id>.front.jpg`, `.back.jpg`, `.icon.jpg`, `stores/<id>.icon.jpg`, `products/<id>.photo.jpg`). Le JSON ne mentionne plus les photos, et le dossier `photos/` n'est plus utilisé.
- **Migration automatique** à la première ouverture, sur Android comme sur le web : les photos sont déplacées et les fiches nettoyées. Une version antérieure de MarkGo passe ensuite en lecture seule sur ce dossier : mettre à jour l'application et la page web ensemble.
- Une photo choisie n'est écrite qu'à l'enregistrement de la fiche : annuler ne laisse plus de fichier.
- Vider la corbeille efface les fiches avec leurs photos.

## [0.4.4] - 2026-12-04

### Ajouté
- Couleur de fond des icônes, au choix dans la fiche d'une carte ou d'un magasin (transparent par défaut), sur Android et sur le web.
- Format : champ optionnel `bgColor` (cartes, magasins).

## [0.4.3] - 2026-12-04

### Ajouté
- Icône personnalisée, sur Android et sur le web : texte libre (6 caractères au plus, l'initiale reste par défaut) ou petite photo qui remplit l'intérieur de l'icône.
- Corbeille (menu ⋮), sur Android et sur le web : liste des cartes et magasins supprimés, restauration, et « Vider la corbeille » qui efface définitivement leurs fichiers et les photos qu'eux seuls utilisaient.
- Format : champs optionnels `iconText` et `iconPhoto` (cartes, magasins), corbeille décrite au § 5.1 de `docs/DATA_FORMAT.md`.

### Corrigé
- Un emoji en début de nom s'affiche entier dans l'icône (il donnait un « ? »).
- Web sur smartphone : le menu ⋮ reste dans l'écran, et glisser vers le bas ne recharge plus la page.

## [0.4.2] - 2026-12-03

### Modifié
- Nouvelles icônes en contour, sur Android et sur le web : carte (rectangle avec bande), magasin (boutique avec toit), liste (page au coin corné). Toutes ont la même hauteur, avec l'initiale centrée.

### Ajouté
- Couleur de la lettre, réglable dans la fiche d'une carte et d'un magasin ; par défaut, celle du contour. Aperçu de l'icône pendant la modification.
- Format : champ optionnel `textColor` pour les cartes et les magasins (`docs/DATA_FORMAT.md` § 4.1 et 4.2). Le schéma reste en version 1 : les versions précédentes conservent ce champ sans l'afficher.

## [0.4.1] - 2026-12-03

Android rattrape la page web (règle de parité).

### Ajouté
- Android : titre MarkGo et barre d'onglets en bas : Cartes, Magasins, Listes.
- Android : onglet Magasins avec la liste des magasins (adresse, nombre de cartes), ajout, modification (nom, adresse, couleur, notes) et suppression.
- Android : onglet Listes, en lecture seule comme sur le web jusqu'à la 0.5.0.

## [0.4.0] - 2026-12-03

Cartes complètes, sur Android et sur le web.

### Ajouté
- Android : scan du code-barres avec l'appareil photo (CameraX et ML Kit, sans connexion) depuis l'édition d'une carte.
- Android : code-barres dessiné sur la fiche, et affichage plein écran pour la caisse avec la luminosité au maximum.
- Android : photos recto et verso, prises avec l'appareil photo ou choisies dans la galerie, réduites à 1280 px sans données EXIF.
- Android et web : import d'un export CSV de Loyalty Card Keychain (menu ⋮), sans doublon si on réimporte le même fichier. Voir `docs/IMPORT.md`.
- Web : création, modification et suppression des cartes et des magasins, favoris, couleurs, photos ajoutées depuis un fichier.
- Web : codes-barres dessinés (bwip-js embarqué dans le dépôt, sans CDN) et affichage plein écran.
- Web : menu ⋮ avec import, ajout et retrait des données de démo, changement de dossier. Un dossier vide est initialisé.
- Page web publiée automatiquement sur GitHub Pages : https://gregzero.github.io/MarkGo/
- Tests web de l'écriture, des photos, de l'import et des données de démo.

### Modifié
- Les listes de courses restent en lecture seule sur le web jusqu'à la 0.5.0.

## [0.3.0] - 2026-12-03

### Ajouté
- Page web pour PC, en lecture seule, à ouvrir dans Chrome ou Edge sans serveur : choix du dossier MarkGo (mémorisé pour le lancement suivant), cartes avec recherche et fiche détaillée (photos comprises), magasins, listes de courses (en cours et archivées).
- Alertes web : conflits Syncthing, fichiers illisibles, dossier créé par une version plus récente. Message clair sur Firefox et Safari.
- Tests du lecteur web sur `samples/`, avec les mêmes résultats attendus qu'Android ; CI web.
- La release contient aussi la page web : `MarkGo-web-<version>.zip`.
- Conversion de l'export Loyalty Card Keychain dans le module Android `core` (menu d'import prévu en 0.4.0), voir `docs/IMPORT.md`.

## [0.2.1] - 2026-12-03

### Ajouté
- Données de démonstration : le menu permet d'ajouter 5 cartes et 3 magasins fictifs, puis de les retirer d'un coup. Ils portent la mention « Démo ».
- Création d'un magasin directement depuis la fiche d'une carte (« Nouveau magasin… »).
- Format : champ commun `demo` pour marquer les objets de démonstration (`docs/DATA_FORMAT.md` § 3.1).

### Modifié
- « Épingler » devient « Favori » dans la fiche et l'édition d'une carte.
- L'APK publié s'appelle désormais `MarkGo-<version>.apk` (par exemple `MarkGo-0.2.1.apk`).

## [0.2.0] - 2026-12-03

### Ajouté
- Projet Android (Kotlin, Jetpack Compose, Gradle avec catalogue de versions), identifiant `com.gregzero.markgo`, Android 8 minimum.
- Module `core` : modèle des données, lecture du dossier MarkGo, écriture atomique, suppression logique, conservation des champs inconnus, détection des conflits Syncthing, lecture seule si le schéma est plus récent. Tests sur `samples/`.
- Choix du dossier par le Storage Access Framework, avec permission persistante ; initialisation d'un dossier vide, confirmation pour un dossier non vide.
- Liste des cartes (épinglées en tête), fiche d'une carte, création, modification et suppression. Le code-barres est saisi à la main et affiché en texte en attendant le scan et le rendu graphique (0.4.0).
- Bandeaux d'alerte : conflits de synchronisation, fichiers illisibles, lecture seule.
- Relecture du dossier au retour dans l'application, pour voir les changements apportés par Syncthing.
- CI GitHub Actions : tests du cœur et APK debug à chaque push ; release automatique avec l'APK quand `VERSION` change.

### Modifié
- `docs/DATA_FORMAT.md` § 6.1 : précision sur l'écriture d'un fichier existant avec le Storage Access Framework.

## [0.1.0] - 2026-12-03

### Ajouté
- Squelette du dépôt : README, licence GPL-3.0, `.gitignore`, dossiers `android/`, `web/`, `docs/`, `samples/`.
- `CLAUDE.md` : concept, architecture, plan de travail et décisions validées.
- Spécification du format de données, schéma version 1 (`docs/DATA_FORMAT.md`) et `.stignore` d'exemple.
- Jeu d'exemples `samples/` avec les résultats attendus (`expected.json`) pour les tests Android et web.

[Non publié]: https://github.com/GregZero/MarkGo/compare/v0.3.0...HEAD
[0.3.0]: https://github.com/GregZero/MarkGo/releases/tag/v0.3.0
[0.2.1]: https://github.com/GregZero/MarkGo/releases/tag/v0.2.1
[0.2.0]: https://github.com/GregZero/MarkGo/releases/tag/v0.2.0
[0.1.0]: https://github.com/GregZero/MarkGo/releases/tag/v0.1.0
