package ir.metromax.profile

/** English titles of the 100 avatars; Persian stays in [AvatarCatalog]. */
internal object AvatarTitles {
    fun en(id: Int): String = titles.getOrElse(id - 1) { Avatars.get(id).title }

    private val titles = listOf(
        "Passenger", "Woman passenger", "Rostam", "Rakhsh", "Arash the archer",
        "Kaveh the blacksmith", "Simurgh", "Gordafarid", "Tahmineh", "Sohrab",
        "Esfandiyar", "Cyrus the Great", "Jamshid", "Fereydun", "Kaykhosrow",
        "Zal", "Rudabeh", "Manijeh", "Bizhan", "Giv",
        "Pouriya-ye Vali", "Garshasp", "Zahhak", "White demon", "Seven-trial dragon",
        "Homa", "Sam", "Gordiyeh", "Shirin", "Farhad",
        "Mehr", "Anahita", "Superhero", "Superheroine", "Supervillain",
        "Supervillainess", "Wizard", "Witch", "Genie", "Lady of the lamp",
        "Vampire", "Vampire countess", "Forest elf", "Elf lady", "Fairy",
        "Fairy man", "Zombie", "Zombie woman", "Ninja", "Astronaut",
        "Galaxy astronaut", "Detective", "Pilot", "Gentleman", "Magician",
        "Troll", "Weightlifter", "Runner", "Swimmer", "Cyclist",
        "Climber", "Skier", "Fencer", "Rider", "Surfer",
        "Rower", "Basketball player", "Water polo player", "Boxer", "Footballer",
        "Gymnast", "Olympic champion", "Firefighter", "Police officer", "Medic",
        "Scientist", "Programmer", "Artist", "Singer", "Chef",
        "Teacher", "Judge", "Farmer", "Mechanic", "Lion",
        "Tiger", "Leopard", "Wolf", "Fox", "Eagle",
        "Owl", "Unicorn", "T-rex", "Dinosaur", "Mammoth",
        "Rhino", "Gorilla", "Shark", "Robot", "Alien",
    )
}
