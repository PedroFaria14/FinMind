export interface Credentials {
  email: string;
  password: string;
}

export interface UserProfile {
  id: string;
  email: string;
  role: 'USER';
  createdAt: string;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: 'Bearer';
  expiresIn: number;
  user: UserProfile;
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

export function parseProfile(value: unknown): UserProfile {
  if (
    !isObject(value) ||
    typeof value['id'] !== 'string' ||
    !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value['id']) ||
    typeof value['email'] !== 'string' ||
    value['email'].length > 254 || !value['email'].includes('@') ||
    value['role'] !== 'USER' ||
    typeof value['createdAt'] !== 'string' || !Number.isFinite(Date.parse(value['createdAt']))
  ) {
    throw new Error('Invalid user profile response');
  }
  // Whitelist fields; never retain a credential-bearing response object.
  return { id: value['id'], email: value['email'], role: 'USER', createdAt: value['createdAt'] };
}

export function parseLogin(value: unknown): LoginResponse {
  if (
    !isObject(value) || typeof value['accessToken'] !== 'string' ||
    value['accessToken'].length > 4096 ||
    !/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(value['accessToken']) ||
    value['tokenType'] !== 'Bearer' || value['expiresIn'] !== 900
  ) {
    throw new Error('Invalid authentication response');
  }
  return { accessToken: value['accessToken'], tokenType: 'Bearer', expiresIn: 900, user: parseProfile(value['user']) };
}
