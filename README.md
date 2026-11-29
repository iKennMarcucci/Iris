> ## Iris – versión de Rekteado (rama `rekteado-vulkan`)
>
> Fork **no oficial** de [IrisShaders/Iris](https://github.com/IrisShaders/Iris), basado en la rama de desarrollo `26.3-new`
> (commit `b125ed3`), para Minecraft 26.3 + Fabric en **Lunar Client**. Es el Iris que necesita el shaderpack
> [Rekteado UltraFast](https://github.com/iKennMarcucci/rekteado-ultrafast). Experimental; misma licencia que Iris (LGPL-3.0).
>
> **Cambios respecto a Iris:**
> - Los *pipelines* de otros mods o clientes (cosméticos de Lunar) que Iris no conoce reciben un programa según su formato de
>   vértices, en vez de no dibujarse.
> - Los buffers creados ya con el formato extendido de Iris (mallas cacheadas, como las de 3D Skins) rellenan sus atributos
>   extra aunque se construyan fuera del dibujado del mundo.
> - Se omite el cálculo de tangentes de entidades y texto cuando ningún programa del pack las usa (mucho menos CPU con
>   muchos jugadores a la vista).
> - Al cambiar de dimensión se conservan los pipelines de origen y destino, y las dimensiones se comparan por valor: los
>   saltos que hacen los servidores con proxy pasan de varios segundos a unos 60 ms.
> - Caché en disco de SPIR-V (`.iris-cache/`), para no recompilar los shaders en cada arranque.
> - El texto (carteles, nombres) no proyecta sombras, y los packs pueden distinguirlo con la constante `lfx_isText`.
> - Uniform `lfx_burnFade`: 1 mientras el jugador arde, apagándose poco a poco.
> - Diagnóstico opcional (líneas `[Iris-stats]` y perfil del hilo de render), apagado por defecto para no gastar CPU;
>   se activa lanzando el juego con `-Diris.rekteado.stats=true`.
> - **Escala de render** (`const float lfxRenderScale`): el mundo se dibuja más pequeño, con su propio buffer de profundidad,
>   y el paso final lo lleva a la ventana; HUD, chat y crosshair siguen a resolución completa. Uniform `lfx_renderScale`.
> - **NVIDIA DLSS** (solo RTX, Vulkan; `const int lfxDlssMode`: 1 DLAA, 2 Calidad, 3 Equilibrado, 4 Rendimiento): el mundo
>   se dibuja a la resolución que pide DLSS con *jitter* (uniform `lfx_jitter`), DLSS reconstruye la imagen a tamaño de
>   ventana y el paso final la lee como `lfx_dlssOutput`. Necesita la carpeta `rekteado-dlss/` en la carpeta del juego, con
>   `rekteado_dlss.dll` y `nvngx_dlss.dll` (ver [rekteado-dlss](https://github.com/iKennMarcucci/rekteado-dlss)); sin ella,
>   o en otras gráficas, DLSS queda apagado y todo funciona igual.
> - **NVIDIA Reflex** (Vulkan, `VK_NV_low_latency2`): modo de baja latencia con *boost*, activado por defecto donde el driver
>   lo ofrece. Se apaga creando un archivo `rekteado-reflex-off` en la carpeta del juego.
>
> **Equipo y ajustes de prueba (240 FPS estables con tope en 240):** RTX 4060 8 GB (driver 621.14), Ryzen 7 5800X3D,
> 32 GB de RAM (10 GB para Minecraft), monitor 1920×1080 a 240 Hz, Windows 11; API de gráficos Vulkan; Lunar Client, Sodium 0.9.3 y
> Rekteado UltraFast v1.2.0 con los ajustes de su README. En zonas con muchísimos jugadores a la vista puede bajar algo.

![Iris: An open-source shaders mod compatible with OptiFine shader packs](docs/banner.png)

# Iris

## Links

* **Visit [our website](https://irisshaders.dev) for downloads and pretty screenshots!**
* * **Visit [Modrinth](https://modrinth.com/shaders) to find shader packs!**
* Visit [our Discord server](https://discord.gg/jQJnav2jPu) to chat about the mod and get support! It's also a great place to get development updates right as they're happening.
* Visit [the developer documentation](https://github.com/IrisShaders/Iris/tree/trunk/docs/development) for information on developing, building, and contributing to Iris!

## FAQ

- Find answers to frequently asked questions on our [FAQ page](docs/faq.md).
- Iris supports almost all shader packs, but a list of unsupported shader packs is available [here](docs/unsupportedshaders.md).
- A list of unfixable limitations in Iris is available [here](docs/usage/limitations.md).

## Why did you make Iris?

Iris was created to fill a void that I saw in the Minecraft customization and graphical enhancement community: the lack of an open-source shaders mod that would let me load my favorite shader packs on modern versions of the game, while retaining performance and compatibility with modpacks. OptiFine, the current dominant mod for loading shader packs, has restrictive licensing that firmly stands in the way of any sort of tinkering, and is fairly notorious for having compatibility issues with the mods that I like. It's also mutually incompatible with Sodium, the best rendering optimization mod in existence by a large margin. ShadersMod was never updated past 1.12, and it lacks support for many of the many modern popular shader packs. So I created Iris, to try and solve these issues, and also address many other longstanding issues with shader packs.

I first and foremost develop Iris to meet my own needs of a performance-oriented shaders mod with good compatibility and potential for tinkering. Iris when paired with Sodium delivers great performance on my machine, finally making it fully possible for me to actually play with shaders instead of just periodically switching them on to take pretty screenshots, then switching them off once I get tired of frame drops. Of course, as it turns out, I'm far from the only person who benefits from the development of Iris, which is why I've decided to release it to the public as an open-source mod.

Canvas is another shaders mod that has already gained some traction. Its big downside for me, however, is the fact that it doesn't support the existing popular OptiFine shader packs that I want to use. This is because it uses a new format for shader packs that isn't compatible with the existing format, in order to achieve many of its goals for better mod integration with shaders. And while Canvas now has a few nice shaders like Lumi Lights, I still want to have the option of using existing shader packs that were designed for OptiFine. Shader packs just aren't interchangeable, just like how you cannot hand a copy of *The Last Supper* to someone who wants a copy of the *Mona Lisa*. They're both great pieces of art, but you absolutely cannot just swap one out for the other. That being said, if you're a fan of the shader packs available for Canvas, then great! Canvas and Iris are both perfectly fine ways to enjoy shaders with Minecraft.

## Goals

These are the goals of Iris. Iris hasn't fully achieved all these goals, however we are getting close.

* **Performance.** Iris should fully utilize your graphics card when paired with optimization mods like Sodium.
* **Correctness.** Iris should try to be as issueless as possible in its implementation.
* **Mod compatibility.** Iris should make a best effort to be compatible with modded environments.
* **Backwards compatibility.** All existing ShadersMod / OptiFine shader packs should just work on Iris, without any modifications required.
* **Features for shader pack developers.** Once Iris has full support for existing features of the shader pipeline and is reasonably bug free, I wish to expand the horizons of what's possible to do with Minecraft shader packs through the addition of new features to the shader pipeline. Unlimited color buffers, direct voxel data access, and fancy debug HUDs are some examples of features that I'd like to add in the future.
* **A well-organized codebase.** I'd like for working with Iris code to be a pleasant experience overall.


## What's the current state of development?

Iris has public releases for the latest version of Minecraft that work with the official releases of Sodium. Iris is generally usable on most shader packs, and most shader packs are being designed with Iris support in mind.

However, Iris is still not complete software. Performance can be improved, and more features are being added for shader developers. There are also some minor missing features from OptiFine that make the implementation incomplete.

## How can I help?

* The Iris Discord server is looking for people willing to provide support and moderate the server! Go to #applications on our server if you'd like to apply.
* Code review on open PRs is appreciated! This helps get important issues with PRs resolved before I give them a look.
* Code contributions through PRs are also welcome! If you're working on a large / significant feature it's usually a good idea to talk about your plans beforehand, to make sure that work isn't wasted.

## Credits

* **TheOnlyThing and Vaerian**, for creating the excellent logo
* **Mumfrey**, for creating the Mixin bytecode patching system used by Iris and Sodium internally
* **The Fabric and Quilt projects**, for enabling the existence of mods like Iris that make many patches to the game
* **JellySquid**, for creating Sodium, the best rendering optimization mod for Minecraft that currently exists, and for making it open-source
* **All past, present, and future contributors to Iris**, for helping the project move along
* **Dr. Rubisco**, for maintaining the website
* **The Iris support and moderation team**, for handling user support requests and allowing me to focus on developing Iris
* **daxnitro, karyonix, and sp614x**, for creating and maintaining the current shaders mods

## License

All code in this (Iris) repository is completely free and open source, and you are free to read, distribute, and modify the code as long as you abide by the (fairly reasonable) terms of the [GNU LGPLv3 license](https://github.com/IrisShaders/Iris/blob/master/LICENSE).

glsl-transformer is licensed under the GNU Affero General Public License version 3. This may affect your ability to distribute Iris.

Though it's not legally required, I'd appreciate it if you could ask before hosting your own public downloads for compiled versions of Iris. Though if you want to add the mod to a site like MCBBS, that's fine, no need to ask me.
