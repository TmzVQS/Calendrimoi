# Calendrimoi

**Un calendrier Android simple, rapide à remplir, qui marche sans Internet et sans compte.**

Vous écrivez « Dentiste mardi à 9h30 » et c'est rangé au bon endroit. Vos agendas Google, Proton ou Apple
peuvent venir s'y ajouter, et tout est gardé dans **un seul fichier de sauvegarde chiffré**, mis à jour tout
seul à chaque changement : si vous supprimez l'appli ou changez de téléphone, vous retrouvez tout.

![Aperçu](docs/apercu.png)

<img src="docs/widgets.png" width="320" alt="Widgets sur l'écran d'accueil">

*Captures faites avec des données de démonstration.*

## Écrire comme on parle

Touchez **+** et écrivez votre rendez-vous en français. Calendrimoi souligne ce qu'il a compris et montre le résultat avant d'ajouter.

| Vous écrivez | Calendrimoi comprend |
|---|---|
| Allez au dentiste lundi | « Allez au dentiste », lundi prochain, toute la journée |
| Rendez-vous le lundi · Rendez-vous lundi | lundi prochain |
| Mardi à 9h30 | mardi prochain à 9 h 30 (et propose vos titres habituels : « Dentiste »…) |
| Dentiste mardi 22 | le prochain mardi qui tombe un 22 |
| Coiffeur vendredi 22 | le 22 n'est pas un vendredi ce mois-ci : **vendredi 22 janvier**, en le précisant |
| rendez-vous 15/12 · le 3 janvier · le 22 | la bonne date, avec l'année suivante si besoin (et c'est dit) |
| Appeler maman demain soir | demain à 19 h |
| Cinéma ce soir 20h45 · Dîner ce soir à 8h | aujourd'hui à 20 h 45 · à 20 h |
| Réunion de 14h à 16h demain · Pot 17h30-19h | une plage horaire |
| Réunion dans 2 h pendant 30 min | dans deux heures, 30 minutes |
| Sport tous les lundis de 18h à 19h | répété chaque semaine |
| Yoga un mercredi sur deux · Loyer le 5 de chaque mois | répétitions |
| Garde alternée un week-end sur deux | samedi et dimanche, une semaine sur deux |
| Vacances du 21 au 27 décembre | sur plusieurs jours |
| Ostéo jeudi en huit · Départ fin janvier · Repas à Noël | les tournures courantes |
| Réunion jeudi 10h @ Salle B · Réunion à Nice jeudi 9h | avec le lieu |
| Mariage samedi 15h à Aix-en-Provence depuis Toulon | avec le départ, pour le temps de trajet |
| Dentiste de Lyon à Paris de 8h à 10h | départ de Lyon, lieu Paris, de 8 h à 10 h |
| Kiné mardi 18h à Hyères à vélo · … à pied | la façon d'y aller |
| Rendez-vous vendredi à 15 heures · Rdv 16-12 10h | les heures en lettres, les dates avec un tiret |

Les titres que vous utilisez souvent sont proposés avec leur heure et leur durée habituelles
(« Dentiste · 9h30 · 1 h »). Écrivez juste « Dentiste » : l'heure habituelle (et le jour, s'il revient
toujours le même) est reprise d'office, dans « Ajouter » comme dans « Plus d'options », et « Pas comme
d'habitude » la retire.

## Ce que fait l'application

- **Année, Mois, Semaine, Jour, Agenda** : l'année entière d'un coup d'œil (touchez le titre du mois ; les jours chargés sont marqués), grille du mois avec les évènements, semaine heure par heure sur 7 colonnes, journée heure par heure (touchez un créneau vide pour y ajouter un rendez-vous), liste des jours à venir.
- **Évènements complets** : journée entière ou heures, plusieurs jours, répétitions (tous les jours, en semaine, toutes les semaines ou toutes les deux semaines avec choix des jours, tous les mois le 15 ou le 3e mardi, tous les ans, jusqu'à une date), rappels multiples, lieu (ouvre le plan), notes, couleur.
- Modifier ou supprimer **seulement une date** d'une série, **celle-ci et les suivantes**, ou **toute la série**.
- **Temps de trajet** : donnez un lieu (« Nice ») et un départ (« Hyères », votre position GPS, ou votre départ habituel des Réglages) ; Calendrimoi indique la durée en voiture (hors circulation), à vélo ou à pied, la distance, l'heure à laquelle partir, propose un rappel avant de partir, et « Y aller avec mon GPS » ouvre l'appli de votre choix (Waze, Google Maps, OsmAnd, Organic Maps…). En tapant une adresse, les rues du même nom les plus proches sont proposées avec leur code postal et leur ville. Calcul par OpenStreetMap (Photon, Nominatim et OSRM), sans identifiant.
- **« Il est l'heure de partir »** : pour les rendez-vous qui ont un lieu, une alerte à l'heure où il faut partir (trajet recalculé dans les heures qui précèdent), avec « Y aller » pour lancer votre GPS. Réglages › Temps de trajet.
- **Rappels d'un geste** : 15 min, 30 min, 1 h, 1 jour, 2 jours avant (plusieurs à la fois), et autant de rappels par défaut que vous voulez.
- Dans « Plus d'options », un titre comme « Garage mercredi 8h30 à Toulon » est compris lui aussi.
- **Rappels** à l'heure exacte, avec « Rappeler plus tard » dans la notification.
- **Jours fériés** français, calculés sans Internet.
- **Recherche** dans les titres, lieux et notes.
- **4 widgets** : prochain rendez-vous (petit, il en montre plus si on l'agrandit), aujourd'hui (une bande), agenda (défile), mois. Ajout en un geste depuis Réglages › Widgets.
- Apparence claire, sombre ou comme le téléphone, numéros de semaine, durée par défaut. Sur un grand écran (tablette, pliant ouvert), les onglets passent dans une colonne à gauche.

## Google, Proton, Apple

Calendrimoi n'a besoin d'aucun compte. Pour retrouver vos agendas existants (Calendriers › Importer ou relier), un mode d'emploi pas à pas est donné pour chaque service :

| | Recevoir | Envoyer |
|---|---|---|
| **Google Agenda** | relié par le compte Google du téléphone : **dans les deux sens** | automatique |
| **Apple (iCloud)** | dans les deux sens avec DAVx5, ou lien public, ou fichier .ics | automatique avec DAVx5, sinon fichier .ics |
| **Proton Calendar** | lien de partage (mis à jour toutes les heures) ou fichier .ics | fichier .ics à importer dans Proton |
| **Autre** (club, école…) | lien iCal / webcal, fichier .ics | fichier .ics |

Un rendez-vous peut aussi être **envoyé** seul (fichier .ics + texte) ou ajouté à une autre appli d'agenda.
Les calendriers reliés restent utilisables hors ligne : les changements partent dès que le réseau revient.

## Sauvegarde

- Un seul fichier, `Téléchargements/Calendrimoi/Calendrimoi.sauvegarde`, **réécrit quelques secondes après chaque ajout, modification ou suppression**.
- **Chiffré** (AES-256-GCM, clé dérivée de votre mot de passe par PBKDF2) : illisible sans le mot de passe.
- Après une réinstallation : « J'ai déjà une sauvegarde » au premier lancement, le mot de passe, et tout revient. Le même fichier continue ensuite d'être mis à jour.
- Vous pouvez choisir un autre emplacement ou envoyer une copie (Proton Drive, e-mail…).

## Sur l'ordinateur

Avec [DomoTech](https://github.com/TmzVQS/DomoTech) (Mac, Windows, Linux), votre agenda s'affiche aussi sur l'ordinateur (mois, semaine, jour, agenda, année, recherche), avec le temps de trajet, les villes proposées, le rendez-vous écrit en une phrase et des rappels. Vous pouvez y **ajouter, modifier ou supprimer des rendez-vous** : ils arrivent dans Calendrimoi au prochain passage de DomoTech sur le Wi-Fi de la maison. Tout reste chiffré avec votre mot de passe de sauvegarde, sans compte ni cloud. Si vous modifiez le même rendez-vous sur le téléphone entre-temps, c'est la version du téléphone qui est gardée.

## Confidentialité

Pas de compte, pas de publicité, aucune statistique. Vos évènements restent dans le stockage privé de l'appli.
Internet ne sert qu'à recharger les abonnements que vous avez ajoutés, à vérifier les mises à jour sur GitHub et, si vous donnez un départ, à calculer le temps de trajet avec OpenStreetMap (sans identifiant).
Les agendas reliés passent par Android : Calendrimoi ne voit ni vos mots de passe ni vos comptes.

## Installation

Téléchargez l'APK de la [dernière version](https://github.com/TmzVQS/Calendrimoi/releases/latest) et ouvrez-le.
L'appli vérifie ensuite elle-même les nouvelles versions (Réglages › Mises à jour). Android 9 ou plus récent.

## Compiler

```sh
./gradlew :app:assembleDebug        # APK de test
./gradlew :app:testDebugUnitTest    # tests (dates en langage naturel, répétitions, iCal, fériés)
scripts/release.sh 1.0.1 "Notes"    # version signée publiée sur GitHub
```

## Licence

[GPL-3.0](LICENSE).
