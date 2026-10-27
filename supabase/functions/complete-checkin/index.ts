import { createClient } from 'npm:@supabase/supabase-js@2'

const url = Deno.env.get('SUPABASE_URL')!
const secret = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? JSON.parse(Deno.env.get('SUPABASE_SECRET_KEYS') ?? '{}').default
const key = Deno.env.get('SUPABASE_ANON_KEY') ?? JSON.parse(Deno.env.get('SUPABASE_PUBLISHABLE_KEYS') ?? '{}').default
const admin = createClient(url, secret, { auth: { persistSession: false } })

Deno.serve(async request => {
  if (request.method !== 'POST') return new Response(null, { status: 405 })
  const token = /^Bearer\s+(.+)$/i.exec(request.headers.get('authorization') ?? '')?.[1]
  if (!token) return new Response(null, { status: 401 })
  const { data: account, error: authError } = await admin.auth.getUser(token)
  if (authError || !account.user) return new Response(null, { status: 401 })
  try {
    const { occurrence_id, evidence } = await request.json()
    const owner = account.user.id
    const user = createClient(url, key, { global: { headers: { Authorization: `Bearer ${token}` } }, auth: { persistSession: false } })
    const { data: occurrence, error } = await user.from('goal_occurrences').select('data').eq('id', occurrence_id).maybeSingle()
    if (error) throw error
    if (!occurrence) return Response.json({ missing: true })
    const photo = evidence?.photo
    if (occurrence.data.goal.ai && typeof photo === 'string' && photo.startsWith(owner + '/')) {
      const endpoint = Deno.env.get('VERIFICATION_URL')
      const verificationKey = Deno.env.get('VERIFICATION_KEY')
      if (endpoint && verificationKey) {
        const { data: image, error: downloadError } = await user.storage.from('checkin-photos').download(photo)
        if (!downloadError && image) {
          try {
            const form = new FormData()
            form.set('goal', occurrence.data.goal.title)
            form.set('image', image, 'capture.jpg')
            const response = await fetch(endpoint, { method: 'POST', headers: { 'X-Verification-Key': verificationKey }, body: form, signal: AbortSignal.timeout(60000) })
            if (response.ok) {
              const { verdict } = await response.json()
              if (verdict === 'accepted' || verdict === 'rejected') {
                const { error: saveError } = await admin.from('photo_assessments').upsert({ owner_id: owner, occurrence_id, photo_path: photo, occurrence_data: occurrence.data, verdict: verdict.toUpperCase() })
                if (saveError) throw saveError
              }
            }
          } catch { /* The RPC reports unavailable AI as retryable. */ }
        }
      }
    }
    const result = await user.rpc('hopin_complete', { occurrence_id, evidence })
    if (result.error) throw result.error
    return Response.json(result.data, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return Response.json({ message: 'Could not save check-in. Please retry.' }, { status: 500 })
  }
})
