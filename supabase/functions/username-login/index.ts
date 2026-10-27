import { createClient } from 'npm:@supabase/supabase-js@2'

const url = Deno.env.get('SUPABASE_URL')!
const serviceKey = JSON.parse(Deno.env.get('SUPABASE_SECRET_KEYS')!)['default']
const publishableKey = JSON.parse(Deno.env.get('SUPABASE_PUBLISHABLE_KEYS')!)['default']
const admin = createClient(url, serviceKey, { auth: { persistSession: false } })

Deno.serve(async (request) => {
  if (request.method !== 'POST') return new Response(null, { status: 405 })
  if (request.headers.get('apikey') !== publishableKey) return new Response(null, { status: 401 })
  const generic = () => Response.json({ message: 'Invalid username or password.' }, { status: 401 })

  try {
    const { username, password } = await request.json()
    const normalized = typeof username === 'string' ? username.trim().toLowerCase() : ''
    if (!/^[a-z][a-z0-9_]{2,19}$/.test(normalized) || typeof password !== 'string' || password.length > 1024) {
      return generic()
    }

    // The service role is used only on the server to resolve the private email.
    const { data: profile, error: profileError } = await admin.from('profiles')
      .select('id').eq('username', normalized).maybeSingle()
    if (profileError || !profile) return generic()

    const { data: account, error: accountError } = await admin.auth.admin.getUserById(profile.id)
    if (accountError || !account.user?.email) return generic()

    // Authenticate the password through Supabase Auth, never against our own table.
    const auth = createClient(url, publishableKey, { auth: { persistSession: false } })
    const { data, error } = await auth.auth.signInWithPassword({ email: account.user.email, password })
    if (error || !data.session) return generic()

    const session = data.session
    return Response.json({
      access_token: session.access_token,
      refresh_token: session.refresh_token,
      expires_in: session.expires_in,
      token_type: session.token_type,
      user: { id: session.user.id },
    }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return generic()
  }
})
