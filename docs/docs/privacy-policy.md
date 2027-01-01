*Effective date: 01.01.2027*

This Privacy Policy applies to the Kcalibi app (the "Application"). The
[Kcalibi project](https://github.com/psm8/kcalibi) (the "Project") is responsible for it. The
Application is provided on an "AS IS" basis.

## Information Collection and Use

What you enter in the Application is stored on your device. The Application sends nothing to the
Project. It sends data only:

- to food databases, as described under [Third-Party Services](#third-party-services)
- to a photo server, if you set one up, as described under [Photos of Food](#photos-of-food) and
  [Products on Receipts](#products-on-receipts)

If backups are turned on in the settings of your device, they can include the data of the Application.

## Photos of Food

You have the option to connect the Application to a photo server that reads the food and its weight
from your photos. Without the address and key of such a server no photo is taken or sent.

When you take a photo of food, the Application sends the photo to the server you set up as soon as it
is taken, together with the names, brands and identifiers of up to 50 foods and recipes from your stashes,
your favorites and your diary. The identifier of a food can be its barcode. The Application adds no location to the photo.

The Application keeps the photos on your device only while the list you took them for is open. It deletes
them when you save or leave the list, or, if the Application was closed before that, the next time you
photograph food. They are not part of the backups of your device.

When you save the list, the Application tells the server, for each photo the server has read, which food
it shows, its weight and whether it was eaten, thrown away or is left. Food you add as new is sent as
left. For eaten food it also sends the identifier of the diary entry. The server uses this to recognize
the same food later.

When the server recognizes food without a pack, such as a tomato, that is not among those foods, the
Application looks up its name in its built-in food database. If the food is not there and you allow
searching USDA FoodData Central, the name is sent there, but not the photo.

The server keeps the photos and passes them, with the names of the foods, to an artificial
intelligence (AI) provider that recognizes the food. How long the photos are kept is decided by
whoever runs the server.

You can ask the server to delete all your photos in the privacy settings of the Application. When you
delete a product or recipe while a server is set up, the Application asks the server to delete the photos
of that food. If the server cannot take what the Application has to tell it, for example because it
cannot be reached, the Application stores that on your device and sends it later. Contact whoever runs the server about copies the AI provider may keep.

The address and key of the server are stored encrypted on your device, and the key is sent only to that
server. You can remove them at any time in the privacy settings of the Application, and no more photos
are sent. Photos sent before stay on the server, so delete them first if you do not want that. Removing
the server also drops everything still waiting to be sent to it, including deletions.

The Application contacts the server also when you enter its address and key, to check them. Each request
names the Application and its version, and the server sees the IP address of your device.

## Products on Receipts

If you set up a photo server, it also suggests what the products on your shop receipts are. Without one,
nothing described here is sent.

For products the Application does not know, it sends the server only the shop, the printed name, the
product number or barcode, the amount, the price and the date. With them it sends the names, brands, pack
sizes and identifiers of up to 1000 foods: your own products and the foods and recipes from your stashes,
your favorites and your diary. The identifier of a food can be its barcode. It does this by itself when a
receipt arrives, when the Application is opened or comes back to the screen, when you open the receipts,
when you choose earlier receipts to add and after you match a product.

When you say what a product is, or that it is not food, the Application sends that choice and its time with
the same data about the product. For a food that is its name, brand, pack size and identifier. The server keeps the choices to suggest better. It passes what it gets to
an artificial intelligence (AI) provider.

You can ask the server to delete everything it stored about your receipts in the privacy settings of the
Application. Choices that were still waiting to be sent are dropped then. Products you match later are sent
again.

## Third-Party Services

The Application searches the food databases below only if you allow it. You can change this at any
time in the privacy settings of the Application. A request contains what is needed to find the food:
the text you search for, a barcode or the identifier of a food. It also names the Application and its
version, and the service sees the IP address of your device, as with any request on the internet.

Even if you do not allow searching, the Application contacts the database a food came from when you
refresh that food, and Open Food Facts when a picture of its product is shown. It also contacts a
service when you enter your account or API key for it, to check them.

The food data found is stored on your device for offline use.

Each service has its own privacy policy:

- [Open Food Facts](https://world.openfoodfacts.org/privacy)</br>
  *You have the option to provide your own Open Food Facts account credentials. These are stored
  encrypted on your device and are sent only to Open Food Facts, to sign you in.*
- [USDA FoodData Central (operated by the United States Department of Agriculture)](https://www.usda.gov/privacy-policy)</br>
  *You have the option to provide your own USDA API key. It is stored encrypted on your device and is
  sent only to this service, with each request.*
- [GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-privacy-statement)</br>
  *Used only if you open a link to it, for example to report a crash. The Application copies the crash
  report to the clipboard, and it is sent only if you paste it there yourself.*

Other links in the Application open websites with their own privacy policies.

## Opt-Out Rights

You can stop all use of the Application at any time by uninstalling it using the standard uninstall
process available on your device or through the application marketplace.

## Children's Privacy

The Application does not knowingly collect any personal information from children under the age of
13\. The Project collects no data from children or adults. Photos of food are sent only to a
photo server that you set up yourself, and so are products on receipts.

## Your Consent

By using the Application, you consent to this Privacy Policy.

## Changes to This Privacy Policy

The Project may update this Privacy Policy from time to time. Any changes will be reflected
on this page. You are advised to review this Privacy Policy periodically for any updates.

## Contact Us

If you have any questions about this Privacy Policy or the Application's practices, please open an
issue of the Project. Issues are public, so leave out personal data:

- [github.com/psm8/kcalibi/issues](https://github.com/psm8/kcalibi/issues)

## Privacy Policy Changelog

This section lists notable updates to this Privacy Policy to help you track what has changed over
time.

### 01.01.2027

- Added what is sent to the photo server about products on receipts, and how to delete it.

### 30.12.2026

- Named Kcalibi and its project as responsible, with the GitHub issues as contact.
- Described what is sent to food databases and when, and that backups of your device can include the data
  of the Application.
- Added that the photo server is told whether food was eaten, thrown away or is left.
- Removed the download of sponsorship information, which the Application does not have.

### 27.12.2026

- Added what is sent to the photo server when you save or delete food, and how to delete all photos.

### 26.12.2026

- Added photos of food, which are sent to a photo server and to an AI provider.

### 26.03.2026

- Added third-party service credential handling for Open Food Facts.
