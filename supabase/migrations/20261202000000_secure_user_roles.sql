-- Replaces scripts/fix-*.sql (2026-12-02 rebuild).
-- The admin policies on user_roles queried user_roles itself -> infinite recursion.
-- scripts/fix-infinite-recursion.sql "fixed" that with UPDATE/INSERT USING (true), which let any
-- signed-in user make themselves admin. Instead: a SECURITY DEFINER helper that reads user_roles
-- without RLS, used by the user_roles policies.

CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (SELECT 1 FROM public.user_roles WHERE user_id = auth.uid() AND role = 'admin');
$$;
REVOKE ALL ON FUNCTION public.is_admin() FROM public;
GRANT EXECUTE ON FUNCTION public.is_admin() TO anon, authenticated, service_role;

DROP POLICY IF EXISTS "Admins can view all roles" ON user_roles;
DROP POLICY IF EXISTS "Admins can update roles" ON user_roles;
DROP POLICY IF EXISTS "Admins can insert roles" ON user_roles;

CREATE POLICY "Admins can view all roles" ON user_roles FOR SELECT USING (public.is_admin());
CREATE POLICY "Admins can update roles" ON user_roles FOR UPDATE USING (public.is_admin()) WITH CHECK (public.is_admin());
CREATE POLICY "Admins can insert roles" ON user_roles FOR INSERT WITH CHECK (public.is_admin());

-- Every new auth user gets a 'user' role (trigger runs as definer, bypasses RLS).
CREATE OR REPLACE FUNCTION public.create_user_role()
RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  INSERT INTO public.user_roles (user_id, role) VALUES (NEW.id, 'user')
  ON CONFLICT (user_id) DO NOTHING;
  RETURN NEW;
EXCEPTION WHEN OTHERS THEN
  RAISE LOG 'create_user_role: %', SQLERRM;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
  AFTER INSERT ON auth.users
  FOR EACH ROW EXECUTE FUNCTION public.create_user_role();

INSERT INTO public.user_roles (user_id, role)
SELECT id, 'user' FROM auth.users
ON CONFLICT (user_id) DO NOTHING;
