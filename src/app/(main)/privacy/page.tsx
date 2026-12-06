import type { Metadata } from 'next'

export const metadata: Metadata = {
  title: 'Privacy policy – Mikva: Kosher Traveler',
  description: 'What the Mikva website and Android app collect, and what they do with it.',
}

const UPDATED = 'December 6, 2026'
const CONTACT = 'info@gettinlost.com'

/** Privacy policy for mikva.yidy.dev and the Android app (dev.yidy.mikva). Linked from Google Play. */
export default function PrivacyPage() {
  return (
    <article className="mx-auto max-w-2xl px-4 py-10 space-y-6 text-sm leading-relaxed">
      <header className="space-y-1">
        <h1 className="text-2xl font-semibold">Privacy policy</h1>
        <p className="text-muted-foreground">Mikva: Kosher Traveler, website and Android app. Last updated {UPDATED}.</p>
      </header>

      <p>
        Mikva helps Jewish travelers find mikvahs, shuls, kosher food, kevarim and hachnasat orchim near them.
        We collect as little as we can. We do not sell data, show ads, or use tracking or advertising IDs.
      </p>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Android app</h2>
        <ul className="list-disc pl-5 space-y-1">
          <li>
            <b>Location.</b> If you allow it, the app reads your location on the phone (or in the car through
            Android Auto) to find places near you. The coordinates are sent to our database only to run that
            search. We do not store them or keep a history of where you have been.
          </li>
          <li>
            <b>Favorites and cached lists</b> stay on your phone. There is no account and no sign-in in the app.
          </li>
          <li>
            <b>Navigate and Call</b> hand the address or phone number to the maps, Waze or dialer app you choose.
            What those apps do is covered by their own policies.
          </li>
          <li>The app does not use analytics, crash-reporting or advertising services.</li>
        </ul>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Website (mikva.yidy.dev)</h2>
        <ul className="list-disc pl-5 space-y-1">
          <li>
            You can browse without an account. If you create one (to add or correct places), we keep your email
            address and the places and changes you submit.
          </li>
          <li>
            Your browser may share your location to center the map. It is used for that search and not stored.
          </li>
          <li>
            Settings like language, theme and your hechsherim are kept in your browser (local storage).
          </li>
          <li>Map tiles and address search are provided by Mapbox, which receives the map area and search text.</li>
        </ul>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Who processes the data</h2>
        <p>
          The database runs on Supabase and the website on Vercel. Like any web server, they keep short-lived
          technical logs (such as IP address and time of request) for security and troubleshooting.
          Data is sent over encrypted connections (HTTPS).
        </p>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Where the listings come from</h2>
        <p>
          Places come from our users, community and kashrut-agency lists, and{' '}
          <a href="https://www.openstreetmap.org/copyright" className="text-primary hover:underline">© OpenStreetMap contributors</a>{' '}
          (ODbL). City and neighborhood names are from{' '}
          <a href="https://www.geonames.org" className="text-primary hover:underline">GeoNames</a> (CC BY 4.0).
          Many kivrei tzadikim come from{' '}
          <a href="https://www.wikidata.org" className="text-primary hover:underline">Wikidata</a> (CC0); their pin shows
          the cemetery, not the exact kever.
        </p>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Children</h2>
        <p>The app and website are not directed at children and we do not knowingly collect their data.</p>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Your choices and deleting data</h2>
        <p>
          You can turn off location access at any time in your phone or browser settings; you can still search
          by name or town. To delete your website account and what is linked to it, email us and we will do it.
        </p>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Contact</h2>
        <p>
          Questions or requests: <a className="underline" href={`mailto:${CONTACT}`}>{CONTACT}</a>.
          If this policy changes, the date at the top changes too.
        </p>
      </section>
    </article>
  )
}
