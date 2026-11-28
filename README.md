# Hotel Simulation

An Android hotel management simulation game. Build and expand your own hotel, hire staff, welcome guests, keep them happy, and manage your finances, all while dealing with random events like VIP arrivals, inspections and emergencies.

## Features

- **Grid-based hotel building**: place bedrooms, a restaurant, a bar, an administration office and elevators on a grid, and upgrade rooms as you grow.
- **Guest management**: guests arrive, check in, order meals, ask for cleaning, complain, and check out, or leave early if unhappy.
- **Staff**: hire receptionists and cleaners, and watch out for fatigue.
- **Economy**: dynamic pricing, wages, expenses, payments and a tax system.
- **Random events**: VIP guests, inspections, emergencies and room maintenance issues.
- **Save / load**: your progress is stored on the device.
- **Tutorial**: an in-game walkthrough for new players.

## Requirements

- Android 11 (API 30) or higher
- Android Studio (recent version) with JDK 11+ and the Android SDK

## Getting Started

1. Clone the repository:
   ```
   git clone <repository-url>
   ```
2. Open the project folder in Android Studio.
3. Let Gradle sync finish.
4. Select an emulator or connected device and press **Run**.

To build from the command line:

```
gradlew assembleDebug
```

## Project Structure

```
app/src/main/java/com/example/hotelsimulation/
├── model/          Hotel data: grid, rooms, guests, finance
├── service/        Game logic: guests, staff, economy, restaurant, random events
├── event/          Event types used by the simulation
├── persistence/    Save and load
├── GameManager     Core game loop and state
├── GameView / GameUI / GameDialog / Tutorial   UI and rendering
└── MainActivity / GameActivity                 Entry points
```

## License

Copyright (c) 2026 Michal Rabinovich. All Rights Reserved.

This software and its associated files (the "Software") are proprietary. No part of the Software may be used, copied, modified, merged, published, distributed, sublicensed, or sold, in whole or in part, without the prior express written permission of the copyright holder.

See the [LICENSE](LICENSE) file for the full text.
