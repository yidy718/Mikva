-- A link to a place that was merged away (/map?place=<hidden duplicate>): the place it was merged into, following the
-- chain, or null. Visitors can't read hidden places, so this answers only "where did it go". Safe to re-run.
CREATE OR REPLACE FUNCTION public.place_redirect(p_id uuid)
RETURNS uuid LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = public AS $f$
DECLARE cur uuid := p_id; nxt uuid; st text; hops int := 0;
BEGIN
  LOOP
    SELECT merged_into, status::text INTO nxt, st FROM places WHERE id = cur;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF st = 'approved' THEN RETURN CASE WHEN cur = p_id THEN NULL ELSE cur END; END IF;
    IF nxt IS NULL OR hops > 10 THEN RETURN NULL; END IF;
    cur := nxt; hops := hops + 1;
  END LOOP;
END $f$;
REVOKE ALL ON FUNCTION public.place_redirect(uuid) FROM public;
GRANT EXECUTE ON FUNCTION public.place_redirect(uuid) TO anon, authenticated;
