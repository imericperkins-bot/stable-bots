# Building StableBots without installing anything

1. Make a free GitHub account and create a new empty repository (private is fine).
2. Upload everything in this folder to it (on the repo page: Add file > Upload files, drag the contents in,
   including the hidden `.github` folder - if it won't upload from the browser, use GitHub Desktop).
3. Open the repo's Actions tab. The "Build StableBots" workflow runs automatically (or press Run workflow).
4. When it turns green, open the run and download the `stablebots-jar` artifact. Unzip it: `stablebots-1.0.0.jar` is the mod
   (ignore the `-sources` jar).
5. Put the jar in your mods folder together with Fabric API for 1.21.11.

If the run turns red, open the failed step and send me the red error lines.
