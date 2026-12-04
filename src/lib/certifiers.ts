// Kashrus agencies whose own lists we import (scripts/import-certifier.py). Key = places.source / place_sources.source.
export interface Certifier {
  label: string // what people call it
  site: string // shown as "checked on <site>"
  pageUrl?: (externalId: string) => string // the place's page on the agency site
}

export const CERTIFIERS: Record<string, Certifier> = {
  mk: { label: 'MK', site: 'mk.ca', pageUrl: id => `https://mk.ca/dining-kosher/${encodeURIComponent(id)}/` },
  ksr: { label: 'KSR', site: 'ksrkosher.com' },
  klbd: { label: 'KLBD', site: 'kosher.org.uk' },
  bdp: { label: 'Beth Din de Paris', site: 'consistoire.org' },
  rcc: { label: 'RCC', site: 'rccvaad.org' },
  rcbc: { label: 'RCBC', site: 'rcbcvaad.org' },
  mbd: { label: 'MK (Manchester)', site: 'mbd.org.uk' },
  crc: { label: 'cRc', site: 'crckosher.org' },
  cor: { label: 'COR', site: 'cor.ca' },
  orb: { label: 'ORB', site: 'orbkosher.com' },
  // researched lists: the hechsher name and site come from place_sources.details / url (CertifiedBy)
  curated: { label: '', site: '' },
  km: { label: 'Kosher Miami', site: 'koshermiami.org', pageUrl: id => `https://koshermiami.org/establishments/${encodeURIComponent(id)}` },
  jsor: { label: 'JSOR', site: 'jsor.org', pageUrl: () => 'https://www.jsor.org/' },
  ft: { label: 'Five Towns Vaad', site: 'vaadhakashrus.org', pageUrl: id => `https://vaadhakashrus.org/listing/${encodeURIComponent(id)}/` },
  stark: { label: 'STAR-K', site: 'star-k.org', pageUrl: id => `https://apiservice.star-k.org/api/Loc/LoadLoc/${encodeURIComponent(id)}` },
  gw: { label: 'Capitol K', site: 'vaadgw.org', pageUrl: () => 'https://vaadgw.org/directory' },
  scrollk: { label: 'Scroll K', site: 'scrollk.org', pageUrl: () => 'https://scrollk.org/kosher-food-establishments/' },
  hka: { label: 'HKA', site: 'kosherhouston.org', pageUrl: () => 'https://kosherhouston.org/kosher-in-houston/' },
  kcor: { label: 'K-COR', site: 'cordetroit.com', pageUrl: () => 'https://cordetroit.com/k-cor/retail/all/' },
  ck: { label: 'Cincinnati Kosher', site: 'cincinnatikosher.org', pageUrl: () => 'https://cincinnatikosher.org/kosher-directory/' },
  clk: { label: 'Cleveland Kosher', site: 'clevelandkosher.org', pageUrl: () => 'https://www.clevelandkosher.org/establishments' },
  chk: { label: 'CHK', site: 'chkosher.org', pageUrl: id => `https://chkosher.org/rtcl_listing/${encodeURIComponent(id)}/` },
}

export const isCertifier = (source: string | null | undefined): source is string => !!source && source in CERTIFIERS
