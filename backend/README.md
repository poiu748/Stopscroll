# API stopScroll

Cette API Java/Spring Boot vérifie la connexion MySQL sur `GET /api/v1/health`.
Les identifiants sont fournis par variables d’environnement et ne sont pas inclus
dans le code source.

## Démarrer l’API et MySQL

Depuis le dossier `backend`, copiez `.env.example` vers `.env`, remplacez les
valeurs de mot de passe, puis lancez :

```powershell
docker compose up --build
```

Vérifiez la connexion :

```powershell
curl.exe http://localhost:8080/api/v1/health
```

Une connexion réussie renvoie `200` et `{"status":"UP","database":"UP"}`.
Si MySQL ne répond pas, l’API renvoie `503` et un état `DOWN`.
Si les ports `3306` ou `8080` sont déjà utilisés, changez `MYSQL_HOST_PORT`
ou `API_HOST_PORT` dans `.env`.
Après une modification des routes de l’API, reconstruisez et redémarrez son
conteneur pour qu’il prenne en compte le nouveau code :

```powershell
docker compose up -d --build api
```

## Synchronisation du temps d’utilisation

Un compte enfant peut envoyer les totaux de ses applications pour une journée
avec `POST /api/v1/me/usage` (authentification Bearer). Le corps contient une
date `yyyy-MM-dd` et une liste `apps` avec `packageName`, `appName` et
`usageMillis`. Les renvois pour une même application et une même journée
remplacent le total précédent.

Le parent peut consulter les données d’un enfant associé avec
`GET /api/v1/family/children/{childId}/usage?date=yyyy-MM-dd`.

## Client Android

Le client Retrofit Java utilise `http://10.0.2.2:8080/` par défaut, adresse de
l’hôte depuis l’émulateur Android. Pour changer l’URL, définissez la propriété
Gradle `STOPSCROLL_API_BASE_URL` en terminant par `/`. Le trafic HTTP en clair
est autorisé uniquement pour la variante `debug`; la variante `release` l’interdit.

Les limites d’applications sont mises en cache localement dans Room via
`StopScrollDatabase`. Les opérations DAO doivent être exécutées hors du thread UI.
