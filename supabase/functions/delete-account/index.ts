import { createClient } from 'npm:@supabase/supabase-js@2'

const url = Deno.env.get('SUPABASE_URL')!
const secretKey = JSON.parse(Deno.env.get('SUPABASE_SECRET_KEYS')!)['default']
const publishableKey = JSON.parse(Deno.env.get('SUPABASE_PUBLISHABLE_KEYS')!)['default']
const admin = createClient(url, secretKey, { auth: { persistSession: false } })

Deno.serve(async (request) => {
  if (request.method !== 'POST') return new Response(null, { status: 405 })
  if (request.headers.get('apikey') !== publishableKey) return new Response(null, { status: 401 })

  const authorization = request.headers.get('authorization') ?? ''
  const token = /^Bearer\s+(.+)$/i.exec(authorization)?.[1]
  if (!token) return new Response(null, { status: 401 })

  // Derive the target only from a verified user token, never from the request body.
  const { data: account, error: authError } = await admin.auth.getUser(token)
  if (authError || !account.user) return new Response(null, { status: 401 })

  const userId = account.user.id
  // Remove private evidence before Auth deletion; failures leave the account retryable.
  for (const bucket of ['checkin-photos', 'avatars']) {
    while (true) {
      const { data: photos, error: listError } = await admin.storage.from(bucket).list(userId, { limit: 100 })
      if (listError) return Response.json({ message: 'Could not list account photos. Please retry.' }, { status: 500 })
      if (!photos?.length) break
      const { error: removeError } = await admin.storage.from(bucket).remove(photos.map(photo => `${userId}/${photo.name}`))
      if (removeError) return Response.json({ message: 'Could not remove account photos. Please retry.' }, { status: 500 })
    }
  }
  const { error: deleteError } = await admin.auth.admin.deleteUser(userId, false)
  if (deleteError) {
    console.error('Could not delete Auth user', deleteError)
    return Response.json({ message: 'Could not delete account. Please try again.' }, { status: 500 })
  }

  // The FK cascade removes the profile. Clean up a pre-existing orphan as well.
  const { data: profile, error: profileError } = await admin.from('profiles')
    .select('id').eq('id', userId).maybeSingle()
  if (profileError) {
    console.error('Could not check profile after Auth deletion', profileError)
    return Response.json({ message: 'Account deleted, but profile cleanup needs attention.' }, { status: 500 })
  }
  if (profile) {
    const { error: cleanupError } = await admin.from('profiles').delete().eq('id', userId)
    if (cleanupError) {
      console.error('Could not remove orphan profile', cleanupError)
      return Response.json({ message: 'Account deleted, but profile cleanup needs attention.' }, { status: 500 })
    }
  }

  return Response.json({ deleted: true }, { headers: { 'Cache-Control': 'no-store' } })
})
