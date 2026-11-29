# Dron (calditosafio) – Fabric 1.21.1

## Dron maligno
- Te persigue, flota a ~3 bloques (se puede matar con espada/flecha), se teletransporta si te alejas.
- Carga un **láser** (partículas moradas convergen al cañón) y dispara; el láser atraviesa el agua, daña y deja **fuego morado**.
- Te agarra la cámara hasta que machaques ESPACIO (no puedes atacar/usar items mientras tanto).
- Tras 2 golpes hay probabilidad de que se le rompan las aspas: cae despacio pero sigue atacando.
- Al morir explota (poder 3) y **luego** suelta drops: chatarra (siempre), núcleo, cerebro y batería (probabilidad).

## Items (resistentes a fuego y explosiones)
Chatarra de dron, Núcleo de dron, Cerebro de dron, Cerebro de dron hackeado, Batería de dron.

## Crafteos
- Cerebro hackeado (sin forma): cerebro + núcleo + 2 chatarra + redstone.
- Dron maligno (bloque): `SCS / SBS` con S=chatarra, C=núcleo, B=cerebro.
- Dron hackeado (bloque): igual pero B=cerebro hackeado.
Los bloques se rompen con pico.

## Mascota
1. Coloca el **dron hackeado** y dale clic derecho con una **batería de dron** → despierta y es tu mascota (se añade al menú).
2. Tecla **M**: menú de mascotas (activar/desactivar, nombre, color). Los **OP** además ven a todos los jugadores, pueden añadir y quitar mascotas.
3. La mascota te sigue (también si te teletransportas), y cada 5 s, si estás herido, te cura medio corazón con un rayo verde + sonido; los bordes de la pantalla se ponen verdes.
(El dron maligno como bloque + batería lo activa como enemigo.)

Los datos de mascotas se guardan en `dronmod_pets.json` dentro del mundo.

## Novedades 2.2
- Menú **COMPAÑEROS** (tecla M) morado: lista a la izquierda, vista 3D del compañero, nombre, color (solo cambia lo cian #166089 del modelo), activar/desactivar, animación de acercamiento.
- **Caldito mascota** (objeto/bloque, en la pestaña creativa "Dron"): colócalo y dale clic derecho (sin batería) para que sea tu compañero. Su color está bloqueado. Mientras está activo, el enemigo que golpeas recibe el efecto **Miedo** (se queda paralizado ~2,5 s) y ves "Infundiste miedo en tu oponente".
- Bloques de dron con su modelo 3D (también en inventario y mano).
- Todo en español (también subtítulos de sonido). Menos partículas al quemarte: solo sobre la persona.
- Pantalla de ESPACIO rediseñada (combo, barra segmentada con mini-dron, señal hackeada).
