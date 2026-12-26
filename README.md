# ThreadBreaker (Fabric 26.3, Java 25)

Version 0.2: arma, combo y jefe Unknown. Sin compilar todavia.

Probar:   .\gradlew.bat runClient
Compilar: .\gradlew.bat build

Arma: /give @s threadbreaker:threadbreaker
(clic corto: golpe normal; mantener M1: dos tajos y taladro)

Jefe (en un mundo con trucos y en una zona plana):
  /unknown spawn    aparece donde estas
  /unknown combo    fuerza dos tajos y taladro
  /unknown circle   fuerza salto y circulo magico
  /unknown rush     fuerza el combo largo del rayo negro
  /unknown hitbox   muestra con particulas donde golpean el taladro y el circulo
  /unknown remove   lo borra con sus efectos

Ataca solo a jugadores en supervivencia o aventura. Rota combo, circulo y combo largo.
Combo largo: el primer tajo se esquiva o bloquea con escudo; la patada tambien.
Los ajustes de dano, distancias y tiempos estan arriba en UnknownBoss.java.

Pendiente: QTE, arena, botin.

## 0.5 (sin compilar todavia)

Jefe: 1500 de vida en 19 barras. El golem solo pone la hitbox.
  /unknown drill     carga con el taladro (cuarto ataque de la rotacion)
  /unknown hp 100    fija la vida, para probar el final

QTE: carga una lanza (clic derecho mantenido) y corre hacia el jefe mientras el
embiste con el taladro (a 7 bloques o menos). 5 teclas de movimiento al azar,
1,2 s cada una. Ganar: parry, 250 de dano y empujon. Fallar o tardar: muerte.
El inventario se pierde al morir salvo con /gamerule keepInventory.

## 0.8: actuacion del QTE (sin compilar todavia)

El forcejeo tiene peso: pies clavados, pelvis y torso que empujan y ceden, temblor,
cabeza y capa con retraso, el jefe se sujeta el brazo del taladro y el jugador agarra
la lanza a dos manos. Cada tecla acertada empuja al jefe (clip `lock_hit`).
Las animaciones se generan con `python3 tools/qte_anim.py` (necesita numpy);
los ajustes estan en `struggle()` y `brace_loop()`.

## 0.9: combo basico, revenge value y desperation move (sin compilar todavia)

- Combo basico (tajo, reves, golpe desde arriba), alternado con los especiales. `/unknown basic`
- Al golpearle fuera de un ataque se tambalea. Cada golpe suma revenge (flojos la mitad); al llegar
  a 7 revienta con una onda (5 de dano, empujon). Se olvida tras 3 s sin golpes. `/unknown revenge`
- Desperation move al 25 % de vida, una vez: salta al punto de spawn, lanza la espada y caen pilares
  en 100x100 durante 1 min. 8 de dano magico, nunca matan. Invulnerable salvo a un tackle
  (chocar esprintando o con la lanza cargada): lo corta y quita 100. `/unknown desperation`

Ajustes: `RevengeValue.java` y las constantes de `UnknownDesperation.java`.
Animaciones: `python3 tools/boss_anim.py`.

## 0.10: inteligencia, revenge nueva y combo de 4 (sin compilar todavia)

- Combo de 4 (`/unknown quad`): diagonal arriba 4, diagonal abajo 4, giro 5, voltereta 7. El de 3 golpes sigue.
- Revenge (`/unknown revenge`): por dano recibido (45), aviso de 2 s, onda de luz y oscuridad de 6 bloques.
- Reacciones: esquiva por la espalda, bloqueo y contra, parada de flechas, espada contra perlas
  (`/unknown evade`, `block`, `throw`). Elige objetivo por amenaza y adapta el ataque.
- Desperation: ya no corta un ataque a medias; aura morada al prepararse.
- Limitaciones: la prediccion de perlas supone arena plana; la flecha se destruye, no rebota.

Ajustes: `Tuning.java`.

## 0.11: fusion (sin compilar todavia)

Une la rama con la IA del jefe (0.10 de arriba) y la rama visual:

- QTE: el forcejeo se desplaza segun tardas o aciertas, destellos y ondas en cada choque, y en el
  remate la lanza se queda en la mano y atraviesa al jefe.
- Efectos de un solo uso en `Fx.java` (`python3 tools/fx_art.py`): arcos, ondas, destellos y pilares
  en combos, revenge y desperation. Poses del jugador para golpe, derribo, rodada y tackle.
- Circulos magicos del desperation: apagados; se activan con `Tuning.MAGIC_CIRCLES`.
- Animaciones: `qte_anim.py` (QTE y jugador), `boss_anim.py` (basico y golpe recibido),
  `reaction_anim.py` (quad, esquiva, bloqueo, lanzamiento, revenge y desperation). En ese orden.
