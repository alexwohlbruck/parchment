import { describe, expect, test } from 'bun:test'
import { businessTags, splitStreet } from './business-tags'

describe('businessTags', () => {
  test('tags a restaurant from its own site', () => {
    expect(
      businessTags(
        {
          name: 'Little Lao',
          types: ['LocalBusiness', 'Restaurant'],
          address: { street: '410 Main Street, Suite 2', locality: 'Durham', region: 'NC', postalCode: '27701', country: 'us' },
          phone: '+1 919-555-0199',
          openingHours: 'Tu-Su 11:00-21:00',
          cuisine: ['Lao', 'Thai Fusion'],
        },
        'https://littlelao.example/',
      ),
    ).toEqual({
      amenity: 'restaurant',
      name: 'Little Lao',
      website: 'https://littlelao.example/',
      'addr:housenumber': '410',
      'addr:street': 'Main Street',
      'addr:unit': '2',
      'addr:city': 'Durham',
      'addr:postcode': '27701',
      'addr:state': 'NC',
      'addr:country': 'US',
      phone: '+1 919-555-0199',
      opening_hours: 'Tu-Su 11:00-21:00',
      cuisine: 'lao;thai_fusion',
    })
  })

  test('leaves the category for the mapper when the site has none, and cuisine off a shop', () => {
    const tags = businessTags({ name: 'Odd Shop', types: ['Organization'], cuisine: ['Italian'] }, 'https://odd.example/')
    expect(tags).toEqual({ name: 'Odd Shop', website: 'https://odd.example/' })
  })
})

test('credits a business without a website to its Facebook page', () => {
  const tags = businessTags({ name: 'El Cerrito', types: ['Restaurant'] }, 'https://www.facebook.com/ElCerrito2024')
  expect(tags['contact:facebook']).toBe('https://www.facebook.com/ElCerrito2024')
  expect(tags.website).toBeUndefined()
})

describe('splitStreet', () => {
  test.each([
    ['123 Main Street', { 'addr:housenumber': '123', 'addr:street': 'Main Street' }],
    ['12-14B Court St', { 'addr:housenumber': '12-14B', 'addr:street': 'Court St' }],
    ['Hauptstraße 5', { 'addr:housenumber': '5', 'addr:street': 'Hauptstraße' }],
    ['Pier 39', { 'addr:housenumber': '39', 'addr:street': 'Pier' }],
    ['The Arcade', { 'addr:street': 'The Arcade' }],
    ['Århusgade 48 st. th', { 'addr:housenumber': '48', 'addr:street': 'Århusgade' }],
    ['Vesterbrogade 12, 2. tv', { 'addr:housenumber': '12', 'addr:street': 'Vesterbrogade' }],
    ['Calle 5 de Mayo 12', { 'addr:housenumber': '12', 'addr:street': 'Calle 5 de Mayo' }],
  ])('%s', (line, expected) => {
    expect(splitStreet(line)).toEqual(expected)
  })
})

test('credits a business without a website to its Instagram profile', () => {
  const tags = businessTags({ name: 'Homestretch Bar', types: ['BarOrPub'] }, 'https://www.instagram.com/homestretchbar')
  expect(tags['contact:instagram']).toBe('https://www.instagram.com/homestretchbar')
  expect(tags.website).toBeUndefined()
})

describe('an office in a tower', () => {
  const dentist = {
    name: 'Dentistry of Uptown Charlotte',
    types: ['Dentist'],
    address: { street: '112 S Tryon St STE 650', locality: 'Charlotte', region: 'NC', postalCode: '28284', country: 'US' },
  }

  test('keeps the suite, and puts it on the floor its number names when the building is that tall', () => {
    const tags = businessTags({ ...dentist, storeys: 18 }, 'https://dentist.example/')
    expect(tags).toMatchObject({ 'addr:housenumber': '112', 'addr:street': 'S Tryon St', 'addr:unit': '650', level: '5' })
  })

  test('leaves the floor out when nothing bounds the guess', () => {
    expect(businessTags(dentist, 'https://dentist.example/').level).toBeUndefined()
    expect(businessTags({ ...dentist, storeys: 2 }, 'https://dentist.example/').level).toBeUndefined()
  })

  test('takes a floor the address states over the suite number', () => {
    const address = { ...dentist.address, street: '112 S Tryon St, 4th Floor, Suite 650' }
    expect(businessTags({ ...dentist, address }, 'https://dentist.example/')).toMatchObject({ 'addr:floor': '4', level: '3' })
  })
})

describe('matching how the business is already mapped', () => {
  test('takes the spelling and tags its other locations agree on', () => {
    const tags = businessTags(
      { name: 'Joe Coffee', types: ['CafeOrCoffeeShop'], canonical: { name: 'Joe Coffee Company', amenity: 'cafe', cuisine: 'coffee_shop' } },
      'https://joe.example/',
    )
    expect(tags).toMatchObject({ name: 'Joe Coffee Company', amenity: 'cafe', cuisine: 'coffee_shop' })
  })

  test('recategorises the place as its other locations are mapped', () => {
    const tags = businessTags({ name: 'Joe', types: ['Restaurant'], canonical: { amenity: 'cafe' } }, 'https://joe.example/')
    expect(tags.amenity).toBe('cafe')
  })

  test('fills a chain in from the Name Suggestion Index', () => {
    const tags = businessTags(
      { name: 'STARBUCKS', types: ['CafeOrCoffeeShop'], address: { street: '1 Main St', country: 'US' } },
      'https://starbucks.example/',
    )
    expect(tags).toMatchObject({ name: 'Starbucks', brand: 'Starbucks', 'brand:wikidata': 'Q37158', amenity: 'cafe' })
  })
})
