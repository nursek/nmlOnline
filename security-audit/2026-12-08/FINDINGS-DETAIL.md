# Constats détaillés — nmlOnline run-1

Le skill exige le détail complet pour les constats `medium`, `high` et `critical`. Les constats `low` sont inclus ci-dessous pour que le correctif et la reproduction restent disponibles, sans changer leur sévérité.

## Bootstrap prod : tout compte nommé « admin » est promu ADMIN

**Sévérité : medium** — vraisemblance low, impact high ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/ProfileController.java:27` (entrypoint) — Tout compte authentifié peut changer son pseudo ; le userId vient de l'attribut de requête posé depuis le JWT, aucun id de body n'est accepté, et SecurityConfig laisse /api/** authenticated.
2. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:95` (propagation) — Le seul contrôle de disponibilité est l'existence exacte du pseudo (hors longueur minimale et no-op si le pseudo est inchangé) ; aucun nom réservé, aucune preuve de possession (mot de passe courant), aucune trace d'audit, aucune rotation de session. Si l'appelant est l'administrateur de bootstrap, « admin » redevient libre.
3. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:308` (propagation) — L'inscription ne vérifie que l'existence exacte du pseudo et force role USER ; rien n'interdit de créer ou de reprendre « admin » quand il est libre.
4. `nml-ms/src/main/java/com/mg/nmlonline/config/ProdAdminInitializer.java:50` (propagation) — Au démarrage, le bootstrap résout le compte uniquement par findByUsername("admin") ; toute ligne portant ce nom devient « le » compte administrateur.
5. `nml-ms/src/main/java/com/mg/nmlonline/config/ProdAdminInitializer.java:56` (propagation) — Le rôle ADMIN et le mot de passe ADMIN_PASSWORD sont appliqués sans vérifier que la ligne était déjà ADMIN ni qu'elle est le compte provisionné par l'opérateur ; la session refresh existante n'est pas révoquée.
6. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:255` (propagation) — POST /api/auth/refresh retrouve le compte par le cookie (hash/JTI) et signe un nouveau jeton depuis user.getRole() ; la ligne promue produit un access token ADMIN, le rôle étant renvoyé à la ligne 262.
7. `nml-ms/src/main/java/com/mg/nmlonline/config/JwtAuthenticationFilter.java:52` (sink) — Le claim role du jeton est traduit en ROLE_ADMIN, ce qui satisfait les règles URL /api/admin/** et les @PreAuthorize hasRole('ADMIN').

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/config/ProdAdminInitializer.java:50` — Résolution du compte administrateur par le pseudo fixe "admin", sans id ni marqueur.
- `nml-ms/src/main/java/com/mg/nmlonline/config/ProdAdminInitializer.java:55` — Le mot de passe de la ligne trouvée est écrasé par ADMIN_PASSWORD sans révoquer refresh_token_hash, qui reste donc valide.
- `nml-ms/src/main/java/com/mg/nmlonline/config/ProdAdminInitializer.java:56` — Le rôle ADMIN est forcé sur la ligne trouvée sans vérifier son rôle antérieur.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:95` — updateUsername ne vérifie que la disponibilité exacte du pseudo et ne réserve pas le nom du bootstrap.
- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:308` — L'inscription ne refuse pas le pseudo réservé : seule la disponibilité exacte est vérifiée ici, et le rôle est forcé à USER ligne 314.
- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:255` — Le refresh signe un access token à partir de la ligne rechargée en base, donc avec le rôle ADMIN forcé au démarrage précédent.
- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:262` — La réponse de refresh expose le rôle lu en base, ce qui rend l'élévation observable côté client.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/JwtService.java:45` — Le rôle est embarqué dans le jeton d'accès.
- `nml-ms/src/main/java/com/mg/nmlonline/config/JwtAuthenticationFilter.java:52` — Le claim role=ADMIN devient ROLE_ADMIN pour la requête.
- `nml-ms/src/main/resources/db/migration/V21__credentials_username_unique.sql:1` — Index unique exact et sensible à la casse : "admin" est une valeur de pseudo libre dès que la ligne précédente est renommée.
- `Dockerfile:49` — L'image livrée active le profil prod par défaut, donc le bootstrap @Profile("prod") s'exécute à chaque démarrage du conteneur.
- `README.md:149` — La documentation décrit ADMIN_PASSWORD comme le mot de passe du compte initial "admin", ce qui confirme l'invariant de nom fixe.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:115` — Changer son mot de passe par PUT /api/profile/password révoque le refresh token (resetRefreshToken) ; le bootstrap qui réécrit le mot de passe ne le fait pas, alors que l'effet d'authentification est le même.
- `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:161` — shouldNotFilter exempte /api/profile/ : le renommage n'exige ni X-Board-Id ni participation à une partie, un jeton valide suffit.
- `nml-ui/src/app/pages/profil/profil.component.ts:84` — Le formulaire /profil de la SPA appelle updateProfileUsername pour tout compte connecté, y compris l'administrateur de bootstrap.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminAuditService.java:63` — L'audit admin enregistre authentication.getName(), soit le pseudo porté par le jeton (mutable) ; l'attribution suit donc les renommages au lieu de l'id du compte.
- `nml-ms/src/main/java/com/mg/nmlonline/config/SecurityConfig.java:66` — La règle /api/** authenticated n'ajoute aucun contrôle de rôle sur PUT /api/profile/username.

**Principal de moindre confiance**

Joueur ordinaire (ROLE_USER) titulaire d'un compte (invité en prod), sans aucun privilège d'administration, qui garde une session ouverte et attend un redémarrage du service.

**Reproduction bornée (interface native, environnement sandboxé)**

1. L'administrateur légitime renomme son compte par le profil : PUT /api/profile/username {"username":"admin-renamed"} -> 200 ; il n'existe plus de ligne username='admin'.
2. Le joueur inscrit un compte (ou utilise un compte existant) puis exécute PUT /api/profile/username {"username":"admin"} -> 200.
3. Au redémarrage prod suivant, ProdAdminInitializer.init() retrouve « admin » = la ligne du joueur, force role=ADMIN et remplace son mot de passe par ADMIN_PASSWORD.
4. Le joueur appelle POST /api/auth/refresh avec son cookie d'avant le redémarrage : valid=true, role=ADMIN, nouveau jeton d'accès.
5. Il appelle une route réservée ADMIN, par exemple GET /api/admin/board-presets -> 200 ; son ancien jeton USER reste 403.

Entrées minimales :

```
PUT /api/profile/username  (Bearer du joueur)  {"username":"admin"}
```
```
POST /api/auth/refresh  Cookie: refresh_token=<cookie émis avant le redémarrage>
```
```
GET /api/admin/board-presets  Authorization: Bearer <access token ADMIN issu du refresh>
```

**Résultat observé**

Vérification indépendante dans le sandbox (ProdBootstrapNameTakeoverTest, commande cd /tmp/work/src/nml-ms && ./mvnw -o -Dtest=ProdBootstrapNameTakeoverTest -DfailIfNoTests=false test ; contexte Spring en profil prod sur PostgreSQL 14 embarqué, 47 migrations Flyway, compilation propre depuis 98b4420) : le bean @Profile("prod") a créé 'admin' au démarrage du contexte ; login admin/ADMIN_PASSWORD -> 200, PUT /api/profile/username 'admin-renamed' -> 200 et findByUsername('admin')==null ; inscription du joueur invité par le code d'invitation prod -> 200 puis PUT /api/profile/username 'admin' -> 200 ; second init() (même corps que le @PostConstruct) -> la ligne du joueur conserve son id, passe role=ADMIN et son mot de passe est écrasé (login avec son ancien mot de passe -> 401, login admin/ADMIN_PASSWORD -> 200) ; POST /api/auth/refresh avec le cookie d'avant le boot simulé -> 200 {"valid":true,"role":"ADMIN"} ; GET /api/admin/board-presets avec le jeton issu du refresh -> 200, avec l'ancien jeton USER -> 403. Tests run 1, Failures 0, Errors 0, BUILD SUCCESS. La reproduction d'origine (ProfileNameBootstrapEscalationTest, profil test, initializer instancié directement) donne le même résultat. Log : agents/v7-bootstrap/scratch/evidence/prod-bootstrap-takeover.log.

**Conditions**

- (system_configuration) Déploiement avec l'image livrée (Dockerfile:49 -> SPRING_PROFILES_ACTIVE=prod), donc ProdAdminInitializer s'exécute à chaque démarrage du conteneur ; en prod l'inscription est fermée sauf REGISTRATION_INVITE_CODE.
- (user_interaction) L'administrateur de bootstrap renomme son compte par le profil ordinaire (PUT /api/profile/username, formulaire /profil) : action permise à tout compte, non auditée et sans preuve de possession, mais non forcée par l'attaquant.
- (authentication_level) L'attaquant est un joueur déjà titulaire d'un compte (invité en prod) et doit conserver un cookie refresh valide pour ce compte au moment du redémarrage ; le mot de passe du compte est écrasé par le bootstrap, seule la session refresh survit.
- (data_state) Entre le renommage de l'administrateur et le redémarrage suivant, la table credentials ne contient plus aucune ligne nommée exactement "admin" ; le pseudo est donc disponible pour n'importe quel autre compte.
- (timing_dependency) Le redémarrage doit survenir après la reprise du pseudo et avant l'expiration du refresh token de l'attaquant (24 h, ou 30 jours avec remember-me) ; l'attaquant peut renouveler sa session tant que son mot de passe n'a pas été écrasé.

**Impact et justification de priorité**

- Vraisemblance low : Il faut que l'administrateur de bootstrap renomme son compte par le profil (action permise et non forcée par l'attaquant) et qu'un joueur déjà inscrit reprenne le pseudo libéré avant le redémarrage suivant en gardant un refresh token valide ; aucun de ces maillons n'est contrôlé par l'attaquant seul.
- Impact high : Élévation complète d'un compte joueur au rôle plateforme ADMIN pour la durée de vie du refresh token (24 h, 30 jours avec remember-me) : toute l'administration de la plateforme (parties, imports/exports, édition de joueurs, audit) devient accessible, et la ligne du joueur devient le compte « admin » dont le mot de passe est ADMIN_PASSWORD, ce qui crée une collision d'identité pour l'opérateur.
- Sévérité globale medium (plafonnée par l'impact démontré).
- Confiance high : Chaîne source complète vérifiée (endpoint de renommage -> UserService -> ProdAdminInitializer -> refresh -> filtre JWT), chaque ligne citée exacte, et aucune couche ne bloque le scénario. Reproduction indépendante en profil prod sur PostgreSQL 14 embarqué : le refresh d'avant le boot simulé obtient role=ADMIN et un 200 sur une route réservée, l'ancien jeton USER reste 403, et le mot de passe du joueur est bien écrasé. La seule condition non contrôlée par l'attaquant est le renommage volontaire de l'administrateur, documenté comme condition et non comme fait externe à valider.

**Plus petit correctif source**

Cesser de dériver l'autorité de bootstrap d'un pseudo mutable : (1) réserver le pseudo de bootstrap à l'inscription et au renommage, et refuser qu'un compte non bootstrap le prenne ; (2) faire échouer le démarrage si la ligne nommée « admin » n'est pas déjà ROLE_ADMIN au lieu de la promouvoir, ou mieux, persister un marqueur stable (colonne dédiée / ligne de réglage portant l'id du compte) et résoudre par cet id ; (3) révoquer le refresh token lors de la promotion et du changement de rôle/mot de passe ; (4) stocker l'id de l'acteur dans admin_audit_log en plus du pseudo pour une attribution stable.

```
// nml-ms/src/main/java/com/mg/nmlonline/config/ProdAdminInitializer.java
        } else {
            // Un compte non administrateur qui détient ce pseudo ne doit jamais être promu par le boot.
            if (!ADMIN_ROLE.equals(user.getRole())) {
                throw new IllegalStateException(
                        "Le pseudo '" + ADMIN_USERNAME + "' appartient à un compte non administrateur : démarrage refusé.");
            }
            user.setPassword(userService.encodePassword(adminPassword));
            userService.resetRefreshToken(user);
            userRepository.save(user);
            log.info("[PROD] Mot de passe admin '{}' ré-appliqué depuis ADMIN_PASSWORD.", ADMIN_USERNAME);
        }
```
```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java
        if ("admin".equals(pseudo)) {
            throw new IllegalArgumentException("Ce pseudo est réservé");
        }
        if (userRepo.findByUsername(pseudo) != null) {
            throw new IllegalArgumentException("Ce pseudo est déjà utilisé");
        }
```
```
// nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java
        if ("admin".equals(req.getUsername())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce pseudo est réservé");
        }
        if (userService.findByUsername(req.getUsername()) != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Utilisateur déjà existant");
        }
```

---

## Tir de soutien sniper : un allié des deux camps frappe son propre allié

**Sévérité : medium** — vraisemblance low, impact medium ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/UnitController.java:157` (entrypoint) — The player C posts a sniper order on the sector T owned by its ally A; authentication and unit ownership are checked (SniperOrderService.place) and the target is adjacent, but alliances are not considered.
2. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperOrderService.java:138` (propagation) — The order is classified SURVEILLANCE because T is owned by an ally: the player declares a defensive action, not an attack.
3. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperService.java:86` (propagation) — At resolution the attacker camp is tested first; inCamp(B, C) is true through the C-B alliance, so C's unit is appended to support.attackers() and the defender camp (ally A) is never evaluated.
4. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperService.java:442` (propagation) — Camp membership is extended to any alliance without checking that the player is also allied with the opposing camp.
5. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/TurnResolutionOrchestrator.java:226` (propagation) — With no independent camp, the conflict is resolved as a duel and support.attackers() is passed as the attacker camp's ranged fire.
6. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/CombatService.java:119` (propagation) — Battle receives the support snipers through setRangedAttackers with no camp or alliance information attached.
7. `nml-ms/src/main/java/com/mg/nmlonline/domain/model/battle/Battle.java:296` (propagation) — The support salvo is resolved against defenderUnits - the camp that contains the shooter's ally - with no friendly-fire filter.
8. `nml-ms/src/main/java/com/mg/nmlonline/domain/model/battle/Battle.java:567` (sink) — The ally's entity is removed from its camp and destroyed; the champion check can then eliminate A's main character, while the alliance remains active.

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperService.java:228` — Sibling control: in the standalone-fire path a firing group is skipped when the target sector belongs to the shooter's side (owner + allies), so no friendly fire is intended.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperService.java:241` — Sibling control: the standalone salvo's targets exclude every entity whose player is in firingSides (the shooter and its allies); the support path has no equivalent filter.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AllianceGraph.java:92` — Ground-combat policy already makes a player allied with a camp skip it (campTargets); with only allied camps left the target is -1, i.e. the player passes its turn.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AllianceGraph.java:65` — camps() deliberately keeps a bridge ally as its own camp, showing the both-allied topology is a supported game state, not an error case.
- `nml-ui/src/app/pages/regles/regles.component.html:739` — Published rule: 'Un joueur allié aux deux camps ne frappe jamais ses alliés : il passe son tour s'il ne lui reste aucun ennemi à frapper.'
- `nml-ui/src/app/pages/regles/tir-a-distance/tir-a-distance.component.html:348` — Published sniper rule: the target-sector role is re-evaluated at resolution 'sans tir ami'.
- `nml-ui/src/app/pages/regles/tir-a-distance/tir-a-distance.component.html:201` — Published rule: the battle report does not name the shooters, which keeps the friendly fire unattributable for the victim.

**Principal de moindre confiance**

Authenticated player C of the game, allied both to defender A and to attacker B, owning one SNIPER unit adjacent to ally A's sector T.

**Reproduction bornée (interface native, environnement sandboxé)**

1. Have C accept an alliance with A and an alliance with B; make sure A and B are not allied.
2. Place one SNIPER unit of C in a sector adjacent to T and POST a sniper order targeting T (the order is reported as SURVEILLANCE).
3. Have B move into T during the turn resolution and resolve the battle at T.
4. Observe that C's salvo is added to the attacker camp's ranged fire and strikes A's units and buildings; A's combat report shows losses without naming the shooter and the C-A alliance is still active.
5. Variant without game access: run the bounded harness above; the production SniperService with a real AllianceGraph backed by the two active alliances returns C's sniper in support.attackers(), and feeding that list into the production Battle.classicCombatConfiguration destroys defender A's unit.

Entrées minimales :

```
POST /api/units/{sniperUnitId}/sniper-orders {"targetSectorNumber": <T>}
```
```
Alliances A-C and B-C active, A-B not allied, at the moment of the battle resolution.
```
```
Local bounded recheck: cd /tmp/work/src/nml-ms && mvn -o -B -Dtest=SniperAllianceFireRecheckTest -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false test
```

**Résultat observé**

Independent verifier recheck (production SniperService with a real AllianceGraph backed by active A-C and B-C alliances, production Battle, run offline inside the approved sandbox): Tests run: 2, Failures: 0, Errors: 0. collectDuelSupport(BOARD, TURN, target, attackerIds=[B], defenderIds=[A]) returns support.attackers() == [C's sniper] although C is allied with A, and support.independents() is empty. Feeding that list into Battle.classicCombatConfiguration(B, A, [B unit], [A unit]) destroys ally A's unit - journal 'Tir à distance : 500 PdF — 1 cible(s) détruite(s)', defender camp empty, 'Vainqueur : AttaquantB'. Standoff variant: with camps [[A],[B],[C]] C's snipers are attributed to camp 0 (ally A) instead of C's own camp 2.

**Conditions**

- (authorization_role) C is a player of the board with an active alliance to defender A and an active alliance to attacker B; A and B are not allied with each other (alliances are not transitive).
- (user_interaction) C places a sniper order from an own SNIPER unit in a sector adjacent to the target sector T (owned or held by ally A) with POST /api/units/{unitId}/sniper-orders.
- (data_state) T is attacked during the turn resolution (B moves in) while C's order is still PENDING; T contains at least one entity of A so the duel has a defender camp whose units can be hit.
- (timing_dependency) C's sniper must not have moved and its home sector must not be a battle sector at the hop where the duel at T is resolved, otherwise invalidReason cancels the order.

**Impact et justification de priorité**

- Vraisemblance low : Requires the unusual both-allied topology (an active alliance with each belligerent), a SNIPER unit adjacent to the target sector, and a battle at that sector in the same turn; the path is deterministic once those conditions hold.
- Impact medium : Game-integrity violation: an ally's salvo damages or destroys the victim's units and buildings and can eliminate its main character, while the alliance, free passage and mutual defence remain active and no betrayal flag/bonus is recorded; the victim cannot attribute the fire from the battle report.
- Sévérité globale medium (plafonnée par l'impact démontré).
- Confiance high : Complete source trace from the sniper-order endpoint to Battle.destroyTarget, with the two sibling controls proving the intended no-friendly-fire policy, and an independently reproduced bounded check of the production SniperService (real AllianceGraph, both alliances active) and Battle classes that folds C's salvo into the attacker camp and destroys ally A's unit.

**Plus petit correctif source**

Make support-fire attribution alliance-aware: abstain when the shooter is allied with the opposing camp (resolve the order without effect), prefer direct camp membership over alliance when picking a camp, and, as defence in depth, drop targets owned by the shooter's allies from each support salvo.

```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperService.java
boolean attackerAlly = inCamp(boardId, order.getPlayerId(), attackerIds);
boolean defenderAlly = inCamp(boardId, order.getPlayerId(), defenderIds);
if (attackerAlly && defenderAlly) {
    // Allié aux deux camps : passe son tour, aucun tir ami possible.
    resolved.add(order);
    continue;
}
if (attackerAlly) {
    attackers.add(unit);
    resolved.add(order);
} else if (defenderAlly) {
    defenders.add(unit);
    resolved.add(order);
} else { ... }
```
```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/SniperService.java
private int campIndex(Long boardId, Long playerId, List<List<Long>> camps) {
    for (int i = 0; i < camps.size(); i++) {
        if (camps.get(i).contains(playerId)) {
            return i;
        }
    }
    for (int i = 0; i < camps.size(); i++) {
        if (inCamp(boardId, playerId, camps.get(i))) {
            return i;
        }
    }
    return -1;
}
```

---

## Un MJ peut créer des comptes globaux et relier un siège joueur via l'import

**Sévérité : medium** — vraisemblance high, impact medium ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AdminController.java:187` (entrypoint) — The import endpoint has no method-level @PreAuthorize, so the class-level hasAnyRole('ADMIN','INSTANCE_ADMIN') at line 50 is the only authorization gate; the password request parameter is accepted at line 190 and forwarded at line 194.
2. `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:100` (propagation) — A board_admins row for the X-Board-Id selected game injects ROLE_INSTANCE_ADMIN into the request-scoped authentication; participates() accepts it, and line 131 explicitly exempts /api/admin/players/import from the game-master player-path confinement.
3. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:90` (propagation) — The existing homonym player on the selected board is deleted before recreation (lines 90-94) with no board.isPreparation() check, so the operation is effective in an active game.
4. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:98` (propagation) — When password is non-blank, ensureCredential(player.getName(), password) is called and the result is bound to the player (line 104); neither the caller's role nor the board phase is checked here, and the existing board-admin guard (lines 100-103) only refuses the MJ's own account, not a newly minted one.
5. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:265` (propagation) — A global credentials row is created for an absent username with role USER and the JSON-derived name and caller-chosen password (lines 265-269); only an existing role ADMIN is refused (lines 257-260), so an MJ-minted account is a real, login-capable platform identity.
6. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:104` (sink) — player.setUserId(user.getId()) attaches the player seat to the MJ-created or MJ-chosen account; the previous account binding is lost with the deleted player row, which is the account-to-player mutation that linkAccount/unlinkAccount restrict to ROLE_ADMIN during preparation.

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AdminController.java:50` — The only authorization on the import endpoint is the class-level hasAnyRole('ADMIN','INSTANCE_ADMIN').
- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AdminController.java:129` — The intended account-linking endpoint PUT /api/admin/players/{id}/account is hasRole('ADMIN') at method level.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:174` — linkAccount refuses outside preparation (same guard in unlinkAccount at line 209); the import path has no equivalent check.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:257` — ensureCredential refuses only an existing account whose role is exactly ADMIN; creating a fresh USER account is not blocked.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:100` — The board-admin guard only rejects the MJ's own account ('Ce compte est MJ de cette partie') and cannot stop a freshly minted account from being bound to the seat.
- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:300` — The registration closure and invite-code gate protect only /api/register, not the import account-creation branch.
- `nml-ms/src/main/resources/application-prod.properties:48` — Production deploys with app.registration.open=false (invite code optional), which the import path bypasses.
- `SECURITY.md:36` — Stated policy: platform operations carry @PreAuthorize("hasRole('ADMIN')") on the method.
- `AGENTS.md:53` — Project rule: ADMIN is global (account, game creation, catalogue) while the MJ role is per game, so account provisioning is outside the per-game MJ's authority.
- `AGENTS.md:55` — Project rule: a game master is never a player of the same game; the import lets the MJ bind a second, attacker-controlled account to a seat in their own game.
- `AGENTS.md:110` — Project rule: platform actions must carry the method-level hasRole('ADMIN') override, which the import endpoint lacks.
- `nml-ui/src/app/pages/game-setup/game-setup.component.ts:220` — The start-game confirmation states accounts can no longer be linked after turn 0, matching the backend preparation guard that the import bypasses.
- `nml-ms/src/main/java/com/mg/nmlonline/config/SecurityConfig.java:65` — The URL rule /api/admin/** admits both ADMIN and INSTANCE_ADMIN, which is why the class-level annotation admits a per-game MJ.
- `nml-ms/src/test/java/com/mg/nmlonline/InstanceAccessTest.java:332` — Existing repository test shows a per-game MJ reaching the import password branch: its request is refused only by ensureCredential's ADMIN-role check, not by the endpoint authorization.
- `agents/h9c-account/artifacts/import-provisioning-test.log:374` — Local check output: '[AUDIT] minted account id=14 role=USER rebound player id=18 old owner still linked on board=false'; the log also records the 403 'Access denied: Access Denied', the successful login and BUILD SUCCESS (Tests run: 1, Failures: 0).

**Principal de moindre confiance**

Per-game game master of the targeted game: an ordinary USER account with a board_admins row for that board, no platform ADMIN role.

**Reproduction bornée (interface native, environnement sandboxé)**

1. Use a scratch copy of the repository at commit 98b4420 with a MockMvc test such as VerifyImportProvisioningTest.
2. Create an active board (Board.currentTurn=2), a USER game master, a board_admins row for that board, a victim player, and another USER account bound to that player.
3. Send PUT /api/admin/players/{victimId}/account with the game master bearer token and X-Board-Id: observe 403.
4. Send the same request with the platform admin token: observe 409 because the game has started.
5. Send POST /api/admin/players/import with the game master token, X-Board-Id, the JSON player file and password=Audit-Pwn-123!: observe 200.
6. Verify the credentials row exists with role USER and the chosen password, the recreated player is bound to it, the previous owner is unlinked, and POST /api/login with that password returns 200 and role USER.

Entrées minimales :

```
multipart file field 'file' = audit_victim.json with body {"name":"audit_victim"}
```
```
multipart form field 'password' = Audit-Pwn-123!
```
```
POST /api/login body {"username":"audit_victim","password":"Audit-Pwn-123!"}
```

**Résultat observé**

Independently reproduced by the verifier on a fresh scratch copy of 98b4420 with a new MockMvc + embedded-PostgreSQL 14 test (VerifyImportProvisioningTest, run under the run-1 sandbox runner: bwrap --unshare-net, read-only repository, scratch-only writes, 600 s cap; command 'cd /tmp/work/src/nml-ms && ./mvnw -o -Dtest=VerifyImportProvisioningTest test'). Setup: board currentTurn=2 (active), MJ role USER with a board_admins row, victim player bound to another USER account. Results: MJ PUT /api/admin/players/{victimId}/account -> 403 (GlobalExceptionHandler logged 'Access denied: Access Denied'); platform-admin -> 409 (preparation guard); a plain participating USER import -> 403; MJ multipart import of a fresh name with password -> 200, creating credentials row 'v5verify_fresh' (id 14, role USER) whose caller-chosen password verified, bound to new player seat id 18; a second MJ import of the existing victim name -> 200, creating another USER credentials row (id 15), deleting the original player row, rebinding recreated seat id 19 to it, with the previous owner no longer linked; POST /api/login with the minted password -> 200 role USER. Tests run: 1, Failures: 0, Errors: 0, BUILD SUCCESS. The candidate's promoted log agents/h9c-account/artifacts/import-provisioning-test.log records the same 403/409/200 contrast with its own ids ('minted account id=14 role=USER rebound player id=18 old owner still linked on board=false', successful login, BUILD SUCCESS).

**Conditions**

- (authorization_role) The caller is a per-game game master: a normal USER account holding a board_admins row for the game selected via X-Board-Id (INSTANCE_ADMIN for that request only), with no platform ADMIN role.
- (data_state) For the lifecycle impact the board is active (currentTurn >= 1); the JSON names an existing player to delete and rebind, or a free name to create a new seat.
- (system_configuration) Production profile deploys with self-registration closed (app.registration.open=false; invite code optional), so the import branch is the remaining account-creation door.
- (user_interaction) The game master sends a multipart player JSON and a non-blank password form field to /api/admin/players/import with their bearer token and the board's X-Board-Id.

**Impact et justification de priorité**

- Vraisemblance high : Any delegated per-game game master can perform it with one authenticated multipart import request; no timing, race, or data prerequisite beyond the board they administer, and the verifier reproduced it end-to-end.
- Impact medium : It restores platform account-provisioning authority to a per-game principal (closed/invite-only registration bypass) and, in an active game, installs a login-capable attacker-controlled credential on a player seat by deleting and rebinding the player, removing the legitimate owner's access and defeating the rule that a game master is never a player of the same game; no platform role is obtained and existing password hashes are never rewritten.
- Sévérité globale medium (plafonnée par l'impact démontré).
- Confiance high : Complete source trace at commit 98b4420 with the intended sibling controls identified, plus the candidate's promoted bounded log and an independent verifier reproduction on embedded PostgreSQL 14 observing the 403/409/200 contrast, a minted USER credential that logs in, and a victim seat deleted and rebound in an active game.

**Plus petit correctif source**

Reserve the account-provisioning branch (a non-blank password) to ROLE_ADMIN, keep MJs able to import account-less players, and mirror linkAccount's preparation guard before any account binding so account-to-player links cannot change once the game has started; align the import's username/password validation with RegisterRequest.

```
// nml-ms/src/main/java/com/mg/nmlonline/api/controller/AdminController.java
    @PostMapping(value = "/players/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PlayerDto> importPlayer(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "password", required = false) String password,
            HttpServletRequest request
    ) throws java.io.IOException {
        if (password != null && !password.isBlank() && !request.isUserInRole("ADMIN")) {
            throw new SecurityException("La création de compte est réservée à l'administrateur plateforme");
        }
        String jsonContent = new String(file.getBytes(), StandardCharsets.UTF_8);
        return ResponseEntity.ok(adminService.importPlayerDto(jsonContent, password, boardId(request)));
    }
```
```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java
        if (password != null && !password.isBlank()) {
            Board targetBoard = boardService.getBoardByIdForUpdate(boardId)
                    .orElseThrow(() -> new IllegalArgumentException("Plateau introuvable : " + boardId));
            if (!targetBoard.isPreparation()) {
                throw new IllegalStateException("La partie a déjà démarré : impossible de relier un compte");
            }
            User user = ensureCredential(player.getName(), password);
            if (boardAdminRepository.existsByBoardIdAndUserId(boardId, user.getId())) {
                throw new IllegalStateException(
                        "Ce compte est MJ de cette partie : un MJ ne peut pas être joueur");
            }
            player.setUserId(user.getId());
        }
```

---

## Supprimer un joueur détruit les unités tierces dans ses secteurs

**Sévérité : low** — vraisemblance low, impact medium ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AdminController.java:197` (entrypoint) — Endpoint admin protégé par hasAnyRole('ADMIN','INSTANCE_ADMIN') au niveau classe ; le MJ est confiné au plateau sélectionné par BoardScopeFilter, puis appelle adminService.deletePlayer(id).
2. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminService.java:395` (propagation) — Charge le joueur ciblé puis délègue à playerService.delete(playerId) dans la même transaction (également atteint par importPlayer qui supprime le joueur homonyme avant de le recréer).
3. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/PlayerService.java:205` (propagation) — Après avoir supprimé toutes les CombatEntity du playerId (lignes 201-204) et avant de supprimer la ligne Player, appelle sectorService.removePlayerFromSectors(id).
4. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SectorService.java:39` (sink) — Pour chaque secteur du joueur, itère sector.getArmy() et exécute em.remove(unit) sur toutes les unités sans condition de playerId, puis sector.getArmy().clear() et remise à zéro des stats du secteur.

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/PlayerService.java:201` — La requête 'select e from CombatEntity e where e.playerId = :id' supprime déjà toutes les entités du joueur ciblé : la boucle par secteur n'est pas nécessaire pour ses propres unités, elle n'existe que pour les autres.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/SectorService.java:40` — em.remove(unit) sans test de getPlayerId() : n'importe quelle unité présente dans le secteur du joueur supprimé est détruite.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/model/sector/Sector.java:79` — Sector.army est une @OneToMany(mappedBy = "sector") sans filtre de propriétaire : elle contient les unités de tous les joueurs localisées dans le secteur.
- `nml-ms/src/main/resources/db/migration/V5__unit_equipments_fk_cascade.sql:27` — La FK unit_equipments.unit_id → combat_entities(id) est ON DELETE CASCADE : quand l'unité d'un tiers est supprimée, ses équipements disparaissent aussi (rows unit_equipments), sans trace ni restauration possible.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/CombatService.java:476` — removeCasualties ne retire que les entités présentes avant la bataille et absentes des survivants : un attaquant survivant reste dans le secteur du défenseur, ce qui rend l'état prérequis courant en fin de résolution.

**Principal de moindre confiance**

Administrateur de la partie (ADMIN plateforme, ou MJ du plateau avec X-Board-Id de sa partie), agissant sur une partie où des unités d'un autre joueur occupent un secteur du joueur ciblé.

**Reproduction bornée (interface native, environnement sandboxé)**

1. Se placer sous PostgreSQL 14 embarqué + Flyway (profil test) pour reproduire la chaîne réelle.
2. Persister une unité appartenant au joueur B (nursek) dans un secteur possédé par le joueur A (lurio) : Sector 13, new Unit(0.0, UnitClass.TIREUR), setPlayerId(B), setSector(secteur), EntityManager.persist + flush.
3. Appeler AdminService.deletePlayer(A.id) (équivalent transactionnel de DELETE /api/admin/players/{id}).
4. Flush puis EntityManager.clear(), et vérifier que l'identifiant de l'unité de B existe encore : assertNotNull.

Entrées minimales :

```
DELETE /api/admin/players/2
X-Board-Id: 2
```
```
POST /api/admin/players/import (multipart, fichier lurio.json, champ name = lurio)
X-Board-Id: 2
```

**Résultat observé**

Reproduction indépendante confirmée sous le sandbox (PostgreSQL 14 embarqué + Flyway, 47 migrations, profil test) : un ADMIN plateforme (testadmin) a envoyé DELETE /api/admin/players/2 avec X-Board-Id: 2 ; la réponse HTTP est 200 et la ligne Player de lurio (id 2) a bien été supprimée ; l'unité du joueur nursek (id 3), persistée dans un secteur possédé par lurio, n'existait plus au contrôle suivant (AssertionFailedError: expected: not <null>). Même résultat que le run d'origine conservé dans agents/h3b-import/artifacts/persistence-delete-scope-check.log.

**Conditions**

- (authorization_role) Le demandeur est ADMIN plateforme, ou MJ du plateau (ligne board_admins → ROLE_INSTANCE_ADMIN pour la requête dont X-Board-Id est ce plateau).
- (data_state) Au moins une unité d'un autre joueur est localisée dans un secteur possédé par le joueur supprimé (état normal en cours de tour : attaque, standoff, ou survivant resté dans un secteur contesté).
- (user_interaction) L'administrateur supprime le joueur (DELETE /api/admin/players/{id}) ou importe un JSON de joueur dont le nom correspond à un joueur existant, puisque l'import supprime l'homonyme avant de le recréer.

**Impact et justification de priorité**

- Vraisemblance low : Nécessite un rôle d'administration de la partie (ADMIN ou MJ) et la présence d'unités d'un tiers dans un secteur du joueur supprimé, état de jeu atteignable (survivant adverse resté dans un secteur contesté) mais non permanent.
- Impact medium : Perte irréversible des unités d'un autre joueur et des objets qu'elles portent (lignes unit_equipments supprimées en cascade), sans action du joueur concerné ; la seule atténuation est que le déclencheur est déjà administrateur de la partie.
- Sévérité globale low (plafonnée par l'impact démontré).
- Confiance high : Chaîne de source complète (endpoint → AdminService → PlayerService → SectorService) et observation locale reproductible sur PostgreSQL 14 avec les migrations réelles ; aucune couche ne filtre par propriétaire avant em.remove. Reproduit indépendamment via le vrai endpoint HTTP en tant qu'ADMIN : l'unité d'un tiers a bien été supprimée avec la ligne du joueur ciblé.

**Plus petit correctif source**

Limiter la purge aux entités du joueur supprimé : ne retirer de sector.army que les unités dont playerId égale la cible (le reste de l'armée d'un tiers doit rester), remettre le secteur neutre sans détruire les unités étrangères, puis recalculer les stats du secteur à partir des entités restantes (les stats ne doivent plus compter les unités supprimées). Ajouter un test de non-régression qui persiste une unité d'un autre joueur dans un secteur du joueur supprimé et vérifie sa survie.

```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/SectorService.java
public void removePlayerFromSectors(Long playerId) {
    List<Sector> playerSectors = sectorRepository.findByOwnerId(playerId);
    for (Sector sector : playerSectors) {
        for (Unit unit : new ArrayList<>(sector.getArmy())) {
            if (playerId.equals(unit.getPlayerId())) {
                sector.getArmy().remove(unit);
                em.remove(unit);
            }
        }
        sector.setOwnerId(null);
        sector.setColor("#ffffff");
        sector.recalculateMilitaryPower();
        sectorRepository.save(sector);
    }
}
```

---

## Rotation du refresh token : réécriture d'une ligne obsolète, changement de mot de passe annulé

**Sévérité : low** — vraisemblance low, impact medium ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:190` (entrypoint) — POST /api/auth/refresh (mapping at line 189) is permitAll and cookie-authenticated: reachable with only the refresh_token cookie; no bearer token and no server-side lock guard the handler.
2. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:228` (propagation) — The credentials row is loaded through UserService.findByRefreshToken and becomes a detached snapshot (open-in-view off, repository transaction ends on return).
3. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/ProfileController.java:42` (propagation) — The owner's PUT /api/profile/password calls UserService.updatePassword (line 42; method mapping at line 39), which runs in its own transaction and commits the new hash plus the refresh-token reset between the rotation's read and its write.
4. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/AuthController.java:251` (propagation) — The rotation persists the snapshot taken at line 228 (after generating the new token at line 249).
5. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:182` (sink) — userRepo.save(detached User) merges all columns; password, role, username and avatarUrl are written back from the stale snapshot and overwrite the committed values, while only the refresh columns were intended to change.

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:178` — saveRefreshToken takes the caller entity, mutates three fields and calls userRepo.save: no @Transactional reload, no targeted update.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:107` — updatePassword is transactional and resets the refresh token (line 115), so the eviction it promises is committed before the racing merge.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/model/user/User.java:13` — The credentials entity declares no @Version, so the merge cannot detect that its snapshot is stale.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/model/player/Player.java:43` — @Version on Player (and Board.java:29) shows the codebase relies on optimistic locking for concurrently written entities, but not for credentials.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java:185` — resetRefreshToken repeats the same stale-merge pattern (used by the refresh-reuse revocation at AuthController.java:235 and by the logout at :333).
- `SECURITY.md:18` — Documented contract: every refresh rotates the token and replaying a rotated token revokes the session - the invariant this race defeats.

**Principal de moindre confiance**

An attacker holding the victim's refresh_token cookie keeps the session alive with POST /api/auth/refresh while the victim tries to evict it with a password change.

**Reproduction bornée (interface native, environnement sandboxé)**

1. Hold a valid refresh_token cookie for the target account, rotate it, keep the newest cookie and retry after the per-address 3 s grace window (earlier retries with the same or the previous token only return the cached response); a fresh source address can start a rotation immediately.
2. While the loop runs, the victim changes the password: the endpoint answers 204 and the server commits the new BCrypt hash plus a refresh-token reset.
3. A rotation whose read (AuthController.java:228) preceded that commit and whose save (line 251) follows it merges the stale snapshot and rewrites the old hash: the next login with the old password succeeds and the refresh session survives the eviction.

Entrées minimales :

```
POST /api/auth/refresh
Cookie: refresh_token=<stolen refresh JWT>
```
```
PUT /api/profile/password
Authorization: Bearer <victim access token>
Content-Type: application/json
{"currentPassword":"oldpass","newPassword":"newpass456"}
```
```
POST /api/login
Content-Type: application/json
{"username":"<victim>","password":"oldpass"}
```

**Résultat observé**

Independently reproduced under the approved sandbox in an embedded PostgreSQL 14 Spring context using the production methods (no HTTP race needed; 1/1 green): a dummy account was created and a real refresh token T0 stored through the production path, then User snapshot = userService.findByRefreshToken(T0) - the exact read of AuthController.java:228 - returned the detached row. The victim side then committed userService.updateUsername(id, 'verify-renamed') and userService.updatePassword(id, 'oldpass123', 'newpass456'): the stored hash became the new BCrypt hash and the refresh columns became NULL. The following rotation write userService.saveRefreshToken(snapshot, hash(T1), T1.jti, T1.expiry) - exactly AuthController.java:251 - rewrote the row: the stored password hash equals the pre-change hash, the new password no longer authenticates, the old password authenticates again, the committed username reverted to its pre-change value, and userService.findByRefreshToken(T1) resolves again, so the session the password change revoked is live. The sequencing control before the stale write showed the new password working, the username updated and the refresh hash NULL. The HTTP-level interleaving itself is inferred from the separate transactions and the absence of a lock or version, not observed.

**Conditions**

- (authentication_level) The attacker holds a valid, unexpired refresh_token cookie for the victim account (stolen from the browser, a backup or a proxy) - exactly the credential the password change is meant to revoke.
- (user_interaction) The victim changes their password with PUT /api/profile/password, the standard reaction to a suspected session theft.
- (timing_dependency) One of the attacker's refresh requests must read the credentials row (AuthController.java:228) before the password-change commit and execute its merge write (AuthController.java:251) after that commit; the two calls run in separate transactions and no lock or version guards the row, and the gap between them contains the request's own BCrypt work. The per-address refresh grace cache (AuthController.java:204-214) returns a cached response for the same or the previous token for 3 seconds, so one source address rotates roughly once per 3 seconds while a fresh source address starts with empty throttle state; the password change answers 204, so the revert is silent.

**Impact et justification de priorité**

- Vraisemblance low : Requires a valid stolen refresh cookie plus the victim's password-change commit landing between the rotation's read (AuthController.java:228) and its merge write (AuthController.java:251), a gap that contains the request's own BCrypt work; the grace cache caps one source address to roughly one real rotation per 3 s (a fresh source address bypasses it) and the victim's 204 hides the revert, so the race is reachable but not certain.
- Impact medium : Defeats the documented eviction of a stolen refresh session (password change) and can revert a role, username or avatar change with the stale snapshot; the attacker keeps account access, but no cross-account data is read.
- Sévérité globale low (plafonnée par l'impact démontré).
- Confiance high : Complete source trace from the permitAll refresh handler to the merge, plus an independent sandboxed PostgreSQL reproduction of the exact read/commit/write ordering with the production methods; only the HTTP-level interleaving is inferred, from the separate transactions and the absence of a lock or version on the credentials row.

**Plus petit correctif source**

Make the token lifecycle write only the three refresh columns inside a transaction that re-reads the row, so it can never persist other account fields. Smallest change: annotate the two UserService methods @Transactional and mutate a freshly loaded managed entity (dirty tracking then writes current, not stale, values). Alternative for a single UPDATE: add a @Modifying @Query update to UserRepository. Add the probe test from this report as the regression case; optionally add @Version to the credentials entity like Player and Board.

```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/UserService.java
    @Transactional
    public void saveRefreshToken(User user, String refreshTokenHash, String refreshTokenJti, Long refreshTokenExpiry) {
        User managed = requireUser(user.getId());
        managed.setRefreshTokenHash(refreshTokenHash);
        managed.setRefreshTokenJti(refreshTokenJti);
        managed.setRefreshTokenExpiry(refreshTokenExpiry);
    }

    @Transactional
    public void resetRefreshToken(User user) {
        User managed = requireUser(user.getId());
        managed.setRefreshTokenHash(null);
        managed.setRefreshTokenJti(null);
        managed.setRefreshTokenExpiry(null);
    }

```

---

## Écritures de propriété de secteur non gardées (legacy /api/boards et pending-captures)

**Sévérité : low** — vraisemblance low, impact low ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/BoardController.java:101` (entrypoint) — PUT /api/boards/{boardId}/sectors/{sectorNumber}/owner is guarded only by hasAnyRole('ADMIN','INSTANCE_ADMIN') (line 101) and path-board == X-Board-Id (lines 109-111); the client-supplied playerId and color are forwarded at line 112.
2. `nml-ms/src/main/java/com/mg/nmlonline/api/controller/PendingCaptureController.java:39` (propagation) — POST /api/admin/pending-captures/{id}/resolve accepts an arbitrary playerId request parameter (line 40) and forwards it with the header-selected board to PendingCaptureService.resolve (line 42); the class guard is hasAnyRole('ADMIN','INSTANCE_ADMIN') (line 21).
3. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/BoardService.java:117` (propagation) — Only board existence (lines 118-121) and target-player board membership (lines 124-128) are checked; no TurnLock, PendingCapture, eliminated-target, player-lock, stats or audit check precedes board.assignOwner and boardRepository.save (lines 130-131).
4. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/PendingCaptureService.java:80` (propagation) — Checks the pending's board (lines 81 and 109-116), the already-resolved flag (lines 82-84) and the target player's board (lines 87-91) but never checks pending.candidateIds(), Player.isEliminated() or TurnLock before board.assignOwner at line 97.
5. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminPlayerEditService.java:265` (propagation) — The sanctioned reassignment enforces requireTurnOpenOnBoard (line 266), unresolved-pending refusal (lines 283-286), player locks (lines 293-297), eliminated-target refusal (lines 298-301), stats recomputation (lines 305-310) and audit (lines 314-316).
6. `AGENTS.md:121` (propagation) — Documented invariant: while TurnLock is held every player mutation is refused and any new mutating service must call turnLock.isLocked(boardId).
7. `nml-ms/src/main/java/com/mg/nmlonline/domain/model/board/Board.java:151` (propagation) — Writes Sector.ownerId and color with no policy check (Sector#setOwnerAndColor, Sector.java:125-128).
8. `nml-ms/src/main/java/com/mg/nmlonline/domain/service/BoardService.java:131` (sink) — Persists the modified board through boardRepository.save without any turn/arbitration guard and without any audit entry.

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/api/controller/BoardController.java:101` — Legacy owner endpoint: role guard only (ADMIN/INSTANCE_ADMIN); reached by a delegated game master.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/BoardService.java:124` — The only restriction on the target player is board membership; no turn-lock, pending-capture or eliminated-state check.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/BoardService.java:131` — Ownership is persisted even when the admin path would refuse it.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminPlayerEditService.java:266` — Sanctioned path refuses any reassignment while the resolution lock is held.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminPlayerEditService.java:283` — Sanctioned path refuses reassignment while an unresolved pending capture exists on the sector.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminPlayerEditService.java:298` — Sanctioned path refuses an eliminated target; the legacy path accepts it.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/AdminPlayerEditService.java:314` — Sanctioned path records AdminAuditAction.REASSIGN_SECTOR; the legacy path records nothing.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/PendingCaptureService.java:87` — resolve validates only the already-resolved flag and the target player's board, never candidate membership or elimination.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/PendingCaptureService.java:97` — resolve writes ownership directly without the turn lock.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/model/alliance/PendingCapture.java:52` — candidateIds() exposes the recorded candidate list that resolve never consults.
- `nml-ui/src/app/pages/turn-management/turn-management.component.html:278` — The game-master UI offers resolve only for pending.candidates, showing the candidate set is the intended target restriction; the server enforces it nowhere.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/TurnLock.java:27` — isLocked is the lock contract that the legacy path and resolve never consult.
- `AGENTS.md:121` — Repository-documented invariant that the legacy ownership write violates.

**Principal de moindre confiance**

Delegated per-game game master (ROLE_INSTANCE_ADMIN for the board), authenticated with its bearer token and selecting the board with X-Board-Id.

**Reproduction bornée (interface native, environnement sandboxé)**

1. Start a board and delegate a game master (board_admins row for the board), or use a platform ADMIN account.
2. Prepare one guarded state: mark a board player eliminated, create an unresolved PendingCapture on a sector, or acquire TurnLock for the board.
3. As the game master, send the legacy owner PUT for that sector and player; observe 200 and the owner changing in the database.
4. Send the equivalent PUT /api/admin/sectors/{sectorNumber}/owner as the same game master with a target different from the current owner; observe 400.
5. As the game master, POST the pending-capture resolve with an eliminated or non-candidate player id; observe 200 and the sector being assigned.

Entrées minimales :

```
PUT /api/boards/2/sectors/1/owner?playerId=17&color=%23ff0000 (X-Board-Id: 2) - eliminated target
```
```
PUT /api/boards/2/sectors/2/owner?playerId=18&color=%2300ff00 (X-Board-Id: 2) - unresolved pending capture id=1 (candidates [19])
```
```
PUT /api/boards/2/sectors/3/owner?playerId=19&color=%230000ff (X-Board-Id: 2) - while TurnLock is held
```
```
POST /api/admin/pending-captures/2/resolve?playerId=17 (X-Board-Id: 2) - eliminated player outside the candidate list
```
```
POST /api/admin/pending-captures/3/resolve?playerId=18 (X-Board-Id: 2) - board player outside the candidate list
```

**Résultat observé**

Independently reproduced with a bounded MockMvc probe on embedded PostgreSQL 14 (scratch copy of commit 98b4420, one test class, dummy players and board_admins row). The delegated game master (board_admins row 2, user 12) received 200 from the legacy owner PUT for the eliminated target (sector 1 -> player 17) after the admin path returned 400 with detail 'Impossible de céder un secteur à un joueur éliminé'; received 200 from the legacy owner PUT while an unresolved pending capture existed on sector 2 (owner 18, pending id 1 left resolved=false) after the admin path returned 400 with detail 'Une capture est en attente sur ce secteur'; and received 200 from the legacy owner PUT while TurnLock was held (sector 3 -> player 19) after the admin path returned 400 with detail 'La résolution du tour est en cours — réessayez après la fin du tour'. POST resolve returned 200 and assigned sectors to an eliminated non-candidate (pending 2 -> player 17) and to a board player outside the candidate list (pending 3 -> player 18), marking both pendings resolved. A successful admin reassignment added a REASSIGN_SECTOR audit row while the legacy reassignment added none. Controls held: a plain player of the board received 403 on the legacy route and a target player from another board received 404. Probe output is retained as evidence/verify-sector-owner.txt, command and limits in evidence/run-metadata.txt.

**Conditions**

- (authorization_role) The caller is authenticated and holds ROLE_INSTANCE_ADMIN for the selected board through a board_admins row (a platform ADMIN also satisfies the method guard).
- (data_state) One of the guarded states applies to the target sector or player: an unresolved PendingCapture row on the sector, an eliminated target player, or an acquired TurnLock for the board.
- (user_interaction) The game master uses PUT /api/boards/{boardId}/sectors/{sectorNumber}/owner (or resolve with a non-candidate/eliminated player id) instead of the guarded PUT /api/admin/sectors/{sectorNumber}/owner; the legacy route has no current client caller and must be crafted manually.

**Impact et justification de priorité**

- Vraisemblance low : Requires an authenticated account with delegated game-master authority on the board (board_admins row); there is no unauthenticated or ordinary-player path, and the legacy endpoint has no current client caller, so the request must be crafted manually.
- Impact low : Corrupts the shared board's ownership state, bypasses the pending-capture arbitration and the resolution lock for players of that game, and leaves the change unaudited; no cross-game access, confidentiality breach or platform-privilege gain.
- Sévérité globale low (plafonnée par l'impact démontré).
- Confiance high : Complete repository-relative trace of both entry points to Sector.ownerId, the guarded sibling control, the documented turn-lock invariant, and an independent bounded MockMvc execution reproducing the 200 vs 400 contrast in all three states plus the candidate/elimination arbitration bypass and the silent-audit delta.

**Plus petit correctif source**

Keep a single guarded writer for Sector.ownerId. Delete the unused legacy endpoint (no current client calls PUT /api/boards/{boardId}/sectors/{sectorNumber}/owner) or delegate it to AdminPlayerEditService.reassignSector. In PendingCaptureService.resolve, require the target to be one of pending.candidateIds(), reject eliminated targets and refuse while TurnLock is held. Add the same turn-lock check to BoardService.assignOwnerToSector if the service is kept for internal callers.

```
// nml-ms/src/main/java/com/mg/nmlonline/api/controller/BoardController.java
// Supprimer assignOwnerToSector du controleur : seul l'ecrivain garde
// PUT /api/admin/sectors/{sectorNumber}/owner (AdminPlayerEditService.reassignSector) doit muter owner_id.
// Aucun client nml-ui n'appelle l'ancienne route (api.service.ts n'utilise que /admin/sectors/...).
```
```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/PendingCaptureService.java
// Injecter aussi TurnLock dans le constructeur du service.
public void resolve(Long boardId, Long pendingId, Long playerId) {
    PendingCapture pending = requirePendingOfBoard(boardId, pendingId);
    if (pending.isResolved()) throw new IllegalStateException("Cette attribution est deja resolue.");
    if (turnLock.isLocked(boardId)) throw new IllegalStateException("Resolution du tour en cours.");
    if (!pending.candidateIds().contains(playerId)) {
        throw new IllegalArgumentException("Le joueur cible n'est pas candidat a cette capture");
    }
    Player target = playerRepository.findById(playerId)
            .filter(p -> boardId.equals(p.getBoardId()))
            .orElseThrow(() -> new IllegalArgumentException("Le joueur cible ne joue pas dans cette partie"));
    if (target.isEliminated()) {
        throw new IllegalArgumentException("Impossible de ceder un secteur a un joueur elimine");
    }
    // ... reprendre le calcul de couleur et board.assignOwner existants
}
```
```
// nml-ms/src/main/java/com/mg/nmlonline/domain/service/BoardService.java
// Injecter TurnLock dans le constructeur si le service est conserve.
public boolean assignOwnerToSector(Long boardId, int sectorNumber, Long playerId, String colorHex) {
    if (turnLock.isLocked(boardId)) {
        throw new IllegalStateException("La resolution du tour est en cours - reessayez apres la fin du tour");
    }
    // ... puis les gardes pending-capture / joueur elimine / verrous joueur de reassignSector
}
```

---

## X-Board-Id révèle l'existence des parties (403 vs 404)

**Sévérité : low** — vraisemblance high, impact low ; confiance high.

**Emplacement source et trace**

1. `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:58` (entrypoint) — Any authenticated /api/** request may name an arbitrary board id in the X-Board-Id header; the header is parsed and used to resolve the tenant.
2. `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:80` (propagation) — When boardRepository.existsById(boardId) is false the filter writes a 404 'Partie inconnue : <raw>' problem+json response and stops the chain.
3. `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:88` (sink) — When the board exists but participates() is false (no ROLE_ADMIN, no request-scoped ROLE_INSTANCE_ADMIN, no players row) the filter writes a 403 'Vous ne participez pas à cette partie.'; the status/message difference discloses that the id is a real game.

**Preuves**

- `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:81` — 404 body built for an unknown board id; the raw header value is echoed, confirming that this branch is the 'no such game' answer.
- `nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java:88` — 403 body built for an existing board without participation, one line after the participation lookup.
- `nml-ms/src/test/java/com/mg/nmlonline/InstanceAccessTest.java:178` — InstanceAccessTest.headerValidationFailsClosed pins the 404 for X-Board-Id 999999, proving the distinguishable behaviour is current and pinned rather than a dead branch.
- `nml-ms/src/test/java/com/mg/nmlonline/InstanceAccessTest.java:219` — InstanceAccessTest.accountOutsideBoardCannotReadIt pins the 403 for an existing board the caller does not play, the other half of the oracle.
- `nml-ms/src/main/java/com/mg/nmlonline/config/MutationRateLimitFilter.java:30` — The only API-wide rate limiter counts an authenticated request only when isMutation(method) is true (POST/PUT/PATCH/DELETE), so repeated GET probes are not throttled.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/service/InstanceService.java:33` — The legitimate game list drops every board where the caller has no role, so other games' existence is not otherwise disclosed to a plain player.
- `nml-ms/src/main/java/com/mg/nmlonline/domain/model/board/Board.java:25` — Board ids are allocated from boards_id_seq (allocationSize 50), so probing the id space also exposes the live ids and their rough creation order.

**Principal de moindre confiance**

Authenticated player account (ROLE_USER) with no role in the game being probed.

**Reproduction bornée (interface native, environnement sandboxé)**

1. Log in as any player account and keep the access token (login is open in dev/test, invite-gated in prod).
2. GET /api/turn/current with the bearer token and X-Board-Id set to a game the caller does not play; record 403.
3. Repeat the same request with X-Board-Id 999999; observe 404 with 'Partie inconnue'.
4. Iterate candidate ids; a 403 identifies an existing game, a 404 a non-existent one.

Entrées minimales :

```
Authorization: Bearer <user access token> + X-Board-Id: <id of a game the caller does not play> -> 403 'Vous ne participez pas à cette partie.'
```
```
Authorization: Bearer <user access token> + X-Board-Id: 999999 -> 404 'Partie inconnue : 999999'
```
```
Authorization: Bearer <user access token> + X-Board-Id: <next candidate id> (repeat over the sequence)
```

**Résultat observé**

Independent verifier probe (IndependenceOracleProbeTest, clean build against commit 98b4420 inside the provided bwrap sandbox: isolated network namespace, empty allowlisted environment, read-only target, scratch-only writes, embedded PostgreSQL 14 with Flyway test schema). A plain ROLE_USER player of the demo board got: GET /api/turn/current with X-Board-Id of a board he does not play -> 403 application/problem+json {"status":403,"title":"Forbidden","detail":"Vous ne participez pas à cette partie."}; the same request with X-Board-Id 999999 -> 404 application/problem+json {"status":404,"title":"Not Found","detail":"Partie inconnue : 999999"}; control call on his own board -> 200; GET /api/instances -> 200 and did not contain the foreign board; no-header call with several boards -> 400 'En-tête X-Board-Id requis : plusieurs parties existent.'. Tests run: 1, Failures: 0, Errors: 0. Log: scratch evidence/oracle-probe.log (promoted by the parent when allowlisted).

**Conditions**

- (authentication_level) Any registered USER account; no participation in the probed game is needed. In production registration is invitation-gated, in dev/test it is open, and demo accounts exist unless removed.
- (data_state) At least one board row exists; an explicit X-Board-Id is accepted on every /api/** request except the documented global exemptions, so the single-board fallback is irrelevant.
- (user_interaction) A sequence of cheap authenticated GET requests over candidate ids; the mutation rate limiter does not apply to reads.

**Impact et justification de priorité**

- Vraisemblance high : Any authenticated account can probe arbitrary ids with cheap GETs; reads are not covered by the 120-mutations-per-minute limiter and board ids follow a sequence.
- Impact low : Only game existence is disclosed (not names, state, players or history); the oracle also reveals which sequence-allocated ids are live games, an approximate game count and their rough creation order.
- Sévérité globale low (plafonnée par l'impact démontré).
- Confiance high : Complete source trace (filter branch, pinned tests) plus an independent bounded MockMvc observation of the 403/404 split on the production engine (embedded PostgreSQL 14, Flyway schema); no layer normalises the two rejections.

**Plus petit correctif source**

Make unknown-board and no-role rejections indistinguishable: return the same 403 participation problem+json for a non-existent board id (keep 400 only for a non-numeric header), then update the pinned 404 assertion. Alternatively return 404 for both cases; what matters is one uniform response for 'not your game'.

```
// nml-ms/src/main/java/com/mg/nmlonline/config/BoardScopeFilter.java
if (!boardRepository.existsById(boardId)) {
    // Même refus qu'une partie existante sans rôle : ne pas révéler l'existence des parties.
    reject(response, HttpStatus.FORBIDDEN, "Vous ne participez pas à cette partie.");
    return;
}
```
```
// nml-ms/src/test/java/com/mg/nmlonline/InstanceAccessTest.java
            mockMvc.perform(get("/api/turn/current")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", "999999"))
                .andExpect(status().isForbidden());
```

