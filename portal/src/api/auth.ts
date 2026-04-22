import axios from 'axios'

export async function validateApiKey(apiKey: string): Promise<void> {
  await axios.get('/api/tenant', {
    headers: { Authorization: `Bearer ${apiKey}` },
  })
}
