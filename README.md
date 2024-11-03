**Cavebros 1.9 and up is located in the Legacy branch, all old launcher updates will happen there!**

If you have any issues find me on discord at @Duron27.

Using shaders from:
-   https://github.com/zesterer/openmw-shaders
-   https://gitlab.com/glassmancody.info/omwfx-shaders

Includes:
-   https://gitlab.com/bmwinger/delta-plugin/-/tree/master
-   https://github.com/rfuzzo/plox

USE AT YOUR OWN RISK!

# Building OpenMW for Android in a docker!

-   To build the docker use the command "sudo docker build -t dockerfile . --progress=plain"
-   To run it use "sudo docker run -it dockerfile"
-   The apk will be at the root directory

# Things I plan to add in the future
-   PLOX - load order sorter
-   TES3MP - this is a dream...maybe way way beyond my skills
-   Some kind of cloud syncing for mod list and saves

This release will start at version 2.0-alpha

# Known bugs.

-   Adding and removing buttons can sometimes glitch. I'll start working through these issues. when in edit mode "+" after adding a button you need to hit "+" again to exit edit mode, I'll fix this when I get a chance.

-   In the mod manager when expanding to move a mod to groundcover all cards expand, I want to fix this but it's been a bit annoying since I'm using for.each loops with cards. Dragging cards to reorganize them is also a bit glitchy. It seems to work correctly despite the animation looking odd.

-   Using the zoom function "*" lets you enter zoom mode, hitting exit will leave zoom mode but you can still use the zoom functions with controls, you'll need to hit "*" again to reset and go to normal mode. This is a bug but I can see it being useful for ranged attacks maybe? idk.

-    Screen Context is lost when you minimise the app. This is patched in the old launcher but I want to use newer methods to do this and remove the need for patches. This will be fixed.

-   Android keyboard, we now have the actual android keyboard. For some reason I'm still looking into the keyboard will pop up at the start of the game and once you make it go away the logcat will just get spammed with a warning. The game still plays but it does affect performance. It's random and as far as I can see its from the openmw version text on the bottom right being clicked by accident (It shouldn't be clickable but it is).

# Missing features. I will be adding these again.

-   Navmesh
-   Delta_Plugin 
-   Groundcoverify

**If you discover any bugs or issues not listed here please reach out on discord @Duron27, or leave an issue here. new feature suggestions are also welcome!**


